package com.gtzc.tweakify.client.state;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.mixin.CreativeModeInventoryScreenSlotWrapperAccessor;
import com.gtzc.tweakify.client.render.FavoriteStarRenderer;
import com.gtzc.tweakify.client.render.GhostItemTint;
import com.gtzc.tweakify.config.FavoritesStorage;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 背包物品收藏：Ctrl+右键收藏、左上角星标、槽位锁定与死亡后的虚影归位。
 *
 * <p>收藏绑定「玩家背包槽位 + 物品签名」：物品签名是去掉数量后的完整物品 JSON，
 * 因此同种物品换了数量也能匹配；槽位被收藏后物品无法移动/拿起/丢弃，
 * 死亡清空背包后槽位仍显示变暗的物品虚影，重新捡起同种物品时自动放回原格。
 *
 * <p>物品的编解码依赖当前世界的注册表（组件里的附魔、药水等内容），
 * 因此只在游戏内解析，主菜单/断线时按无虚影处理。
 */
public final class ItemFavoriteService {
	private static final Gson GSON = new Gson();

	// 自动归位的检查间隔（tick）：避免每帧遍历背包并发送点击包。
	private static final int AUTO_RETURN_INTERVAL = 10;
	// 归位失败（服务端拒绝/同步延迟）后的重试间隔：避免每 tick 反复发包。
	private static final int AUTO_RETURN_FAILURE_COOLDOWN = 60;

	// 槽位 -> 已解析的虚影物品：物品数据变化时重建，避免每帧解析 JSON。
	private static final Map<Integer, GhostCache> GHOST_CACHE = new HashMap<>();

	private static int autoReturnCooldown;

	private record GhostCache(String itemId, String data, ItemStack stack) {
		boolean matches(FavoritesStorage.ItemFavorite favorite) {
			return Objects.equals(itemId, favorite.itemId())
				&& Objects.equals(data, favorite.data());
		}
	}

	private ItemFavoriteService() {
	}

	// 物品收藏总开关：跟随收藏系统总开关，关闭后不画星、不锁槽。
	public static boolean enabled() {
		TweakifyModConfig config = TweakifyMod.config();
		return config.general.favoriteSystem && config.general.favoriteItems;
	}

	// 锁定：被收藏槽位不能被移动/拿起/丢弃。
	public static boolean lockEnabled() {
		return enabled() && TweakifyMod.config().general.favoriteItemLock;
	}

	// 死亡保留：空槽显示虚影，捡起同种物品后自动归位。
	public static boolean deathReturnEnabled() {
		return enabled() && TweakifyMod.config().general.favoriteItemDeathReturn;
	}

	// 槽位是否属于玩家背包（快捷栏 + 主背包），是则返回 0 ~ 35 的背包下标。
	public static int playerSlotIndex(Slot slot) {
		if (slot == null) {
			return -1;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.player == null) {
			return -1;
		}
		LocalPlayer player = client.player;
		// 创造模式“背包”页把 InventoryMenu 套进 SlotWrapper，直接读 getContainerSlot()
		// 会得到菜单下标（快捷栏 36–44、盔甲 5–8），必须回到真实槽位再取背包下标。
		Slot actual = slot instanceof CreativeModeInventoryScreenSlotWrapperAccessor wrapper
			? wrapper.tweakify$target()
			: slot;
		if (!(actual.container instanceof Inventory inventory) || inventory != player.getInventory()) {
			return -1;
		}
		int index = actual.getContainerSlot();
		if (index < FavoritesStorage.MIN_ITEM_FAVORITE_SLOT
			|| index > FavoritesStorage.MAX_ITEM_FAVORITE_SLOT) {
			return -1;
		}
		return index;
	}

	// Ctrl+右键切换收藏并消费点击：返回 true 表示本次点击已被处理。
	public static boolean handleFavoriteToggle(Slot slot, int mouseButton, ContainerInput type) {
		if (!enabled() || mouseButton != 1 || type != ContainerInput.PICKUP) {
			return false;
		}
		if (!isControlDown()) {
			return false;
		}
		int index = playerSlotIndex(slot);
		if (index < 0) {
			return false;
		}
		toggle(index, slot.getItem());
		return true;
	}

	// 已收藏且需要保护的槽位：空槽（等待归位）或槽内仍是收藏签名对应的物品。
	// 槽里被塞入签名不一致的外来物品时不再锁定，让玩家可以把物品取走，避免永久锁死。
	public static boolean shouldBlockClick(Slot slot) {
		int index = playerSlotIndex(slot);
		return index >= 0 && isLockedSlotIndex(index);
	}

	// 按背包下标判定锁定：供 SWAP 目标槽、自动换装等非槽位点击路径复用。
	public static boolean isLockedSlotIndex(int index) {
		if (!lockEnabled()
			|| index < FavoritesStorage.MIN_ITEM_FAVORITE_SLOT
			|| index > FavoritesStorage.MAX_ITEM_FAVORITE_SLOT) {
			return false;
		}
		FavoritesStorage.ItemFavorite favorite = FavoritesStorage.itemFavorite(index);
		if (favorite == null) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.player == null) {
			return false;
		}
		ItemStack stack = client.player.getInventory().getItem(index);
		return stack.isEmpty() || matches(stack, favorite);
	}

	// 背包里是否存在会被“清空背包”销毁的收藏物品：用于拦截创造模式垃圾桶的 Shift 批量清除。
	public static boolean hasProtectedStacks() {
		if (!lockEnabled()) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.player == null) {
			return false;
		}
		Inventory inventory = client.player.getInventory();
		for (FavoritesStorage.ItemFavorite favorite : FavoritesStorage.itemFavorites()) {
			ItemStack stack = inventory.getItem(favorite.slot());
			if (!stack.isEmpty() && matches(stack, favorite)) {
				return true;
			}
		}
		return false;
	}

	// 双击收集（PICKUP_ALL）会把光标上的同种物品从整个菜单吸过来；
	// 只要任一锁定槽里有同种物品就整次拦截，否则收藏物品会被间接移出。
	// 目标物是光标栈（不是被点击槽）：双击空槽触发时被点击槽是空的。
	public static boolean shouldBlockPickupAll(ItemStack target) {
		if (!lockEnabled() || target == null || target.isEmpty()) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.player == null) {
			return false;
		}
		Inventory inventory = client.player.getInventory();
		for (FavoritesStorage.ItemFavorite favorite : FavoritesStorage.itemFavorites()) {
			if (!isLockedSlotIndex(favorite.slot())) {
				continue;
			}
			ItemStack stack = inventory.getItem(favorite.slot());
			if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, target)) {
				return true;
			}
		}
		return false;
	}

	// 背包菜单槽位号是否处于锁定（供创造模式逐槽清空等直接操作菜单的路径使用）：
	// 主背包 9–35 与背包下标一致，快捷栏 36–44 对应 0–8，其余槽位不参加收藏。
	public static boolean isLockedMenuSlot(int menuSlot) {
		int index = inventoryIndexForMenuSlot(menuSlot);
		return index >= 0 && isLockedSlotIndex(index);
	}

	// 背包菜单槽位号 → 背包下标；合成/盔甲/副手等不参加收藏的槽位返回 -1。
	public static int inventoryIndexForMenuSlot(int menuSlot) {
		if (menuSlot >= InventoryMenu.USE_ROW_SLOT_START
			&& menuSlot < InventoryMenu.USE_ROW_SLOT_END) {
			return menuSlot - InventoryMenu.USE_ROW_SLOT_START;
		}
		if (menuSlot >= InventoryMenu.INV_SLOT_START && menuSlot < InventoryMenu.INV_SLOT_END) {
			return menuSlot;
		}
		return -1;
	}

	// 槽位上的收藏记录；没有收藏时为 null。
	public static FavoritesStorage.ItemFavorite favoriteAt(int slot) {
		return FavoritesStorage.itemFavorite(slot);
	}

	// 切换收藏：已收藏则取消，否则记录当前物品。
	public static boolean toggle(int slot, ItemStack stack) {
		if (slot < FavoritesStorage.MIN_ITEM_FAVORITE_SLOT
			|| slot > FavoritesStorage.MAX_ITEM_FAVORITE_SLOT) {
			return false;
		}
		if (FavoritesStorage.isItemFavorite(slot)) {
			FavoritesStorage.clearItemFavorite(slot);
			GHOST_CACHE.remove(slot);
			return false;
		}
		if (stack.isEmpty()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (id == null) {
			return false;
		}
		FavoritesStorage.setItemFavorite(slot, id.toString(), stack.getCount(), encodeStack(stack));
		return true;
	}

	// 容器槽位显示：有收藏时画星标；槽内为空且开启死亡继承时画变暗的物品虚影。
	public static void renderSlotDecorations(GuiGraphicsExtractor gui, Slot slot,
											 int mouseX, int mouseY) {
		// 总开关关闭时先退出：不必解析槽位归属或查询收藏表。
		if (!enabled()) {
			return;
		}
		int index = playerSlotIndex(slot);
		if (index < 0) {
			return;
		}
		boolean hovered = mouseX >= slot.x && mouseX < slot.x + 16
			&& mouseY >= slot.y && mouseY < slot.y + 16;
		renderFavoriteAt(gui, index, slot.getItem(), slot.x, slot.y, hovered);
	}

	// HUD 快捷栏：槽位 0–8，x/y 为原版快捷栏物品左上角；没有鼠标悬停状态。
	public static void renderHudSlotDecorations(GuiGraphicsExtractor gui, int index, ItemStack stack,
												 int x, int y) {
		if (!enabled()) {
			return;
		}
		renderFavoriteAt(gui, index, stack, x, y, false);
	}

	private static void renderFavoriteAt(GuiGraphicsExtractor gui, int index, ItemStack stack,
										 int x, int y, boolean hovered) {
		FavoritesStorage.ItemFavorite favorite = FavoritesStorage.itemFavorite(index);
		if (favorite == null) {
			return;
		}
		// 槽里是签名不一致的外来物品：该槽不再受保护（可自由取走），也不画星避免误导。
		if (!stack.isEmpty() && !matches(stack, favorite)) {
			return;
		}
		if (stack.isEmpty() && deathReturnEnabled()) {
			ItemStack ghost = ghostOf(favorite);
			if (!ghost.isEmpty()) {
				ghost.setCount(favorite.count());
				// 只登记物品位置：GUI 渲染器按坐标把该物品纹理调暗，槽位背景保持原样。
				// 悬停且光标有物品时，光标物品与槽位同坐标，跳过登记避免把它一起压暗。
				if (!hovered || !hasCarriedItem()) {
					GhostItemTint.mark(x, y);
				}
				gui.item(ghost, x, y);
			}
		}
		// 槽位只有 16 像素：星标取配置尺寸的一半（6 ~ 10 像素）并固定在左上角。
		int size = Math.max(6, Math.min(10, FavoriteStarRenderer.starSize() / 2));
		FavoriteStarRenderer.drawStarSized(gui, x + 1, y + 1, true, hovered, size);
	}

	// 每 tick 驱动：收藏槽为空时，在背包里寻找签名一致的物品并自动放回原格。
	public static void tick(Minecraft client) {
		if (!deathReturnEnabled()) {
			return;
		}
		if (autoReturnCooldown > 0) {
			autoReturnCooldown--;
			return;
		}
		LocalPlayer player = client.player;
		if (player == null || client.gameMode == null || client.level == null
			// 打开任何界面时不动背包：避免与玩家正在进行的拖拽/合成互相干扰。
			|| client.gui.screen() != null) {
			return;
		}
		List<FavoritesStorage.ItemFavorite> favorites = FavoritesStorage.itemFavorites();
		if (favorites.isEmpty()) {
			return;
		}
		Inventory inventory = player.getInventory();
		AbstractContainerMenu menu = player.inventoryMenu;
		if (menu == null) {
			return;
		}
		for (FavoritesStorage.ItemFavorite favorite : favorites) {
			int target = favorite.slot();
			if (!inventory.getItem(target).isEmpty()) {
				continue;
			}
			int source = findSourceSlot(inventory, target, favorite);
			if (source < 0) {
				continue;
			}
			if (moveToSlot(client, menu, inventory, source, target)) {
				autoReturnCooldown = AUTO_RETURN_INTERVAL;
			} else {
				// 失败时退避：目标槽被服务端拒绝或本地预测未生效，下一轮再试。
				autoReturnCooldown = AUTO_RETURN_FAILURE_COOLDOWN;
			}
			return;
		}
	}

	// 断线时释放虚影缓存：注册表随世界卸载，旧 ItemStack 不能带到下一个存档。
	public static void reset() {
		GHOST_CACHE.clear();
		autoReturnCooldown = 0;
	}

	// 丢弃保护：当前选中槽（快捷栏）是否仍处于锁定状态。
	public static boolean isSelectedSlotLocked() {
		Minecraft client = Minecraft.getInstance();
		return client != null && client.player != null
			&& isLockedSlotIndex(client.player.getInventory().getSelectedSlot());
	}

	// 光标是否拿着物品：与虚影槽位同坐标时避免把光标物品一起压暗。
	private static boolean hasCarriedItem() {
		Minecraft client = Minecraft.getInstance();
		return client != null && client.player != null
			&& !client.player.containerMenu.getCarried().isEmpty();
	}

	private static int findSourceSlot(Inventory inventory, int target,
									  FavoritesStorage.ItemFavorite favorite) {
		int sameCount = -1;
		int anyMatch = -1;
		for (int i = FavoritesStorage.MIN_ITEM_FAVORITE_SLOT;
			 i <= FavoritesStorage.MAX_ITEM_FAVORITE_SLOT; i++) {
			if (i == target || FavoritesStorage.isItemFavorite(i)) {
				continue;
			}
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty() || !matches(stack, favorite)) {
				continue;
			}
			if (stack.getCount() == favorite.count()) {
				sameCount = i;
				break;
			}
			if (anyMatch < 0) {
				anyMatch = i;
			}
		}
		return sameCount >= 0 ? sameCount : anyMatch;
	}

	// 两次背包内点击：先拿起来源格，再放进收藏格。
	private static boolean moveToSlot(Minecraft client, AbstractContainerMenu menu,
									  Inventory inventory, int source, int target) {
		int sourceSlot = menuSlotId(menu, inventory, source);
		int targetSlot = menuSlotId(menu, inventory, target);
		if (sourceSlot < 0 || targetSlot < 0) {
			return false;
		}
		client.gameMode.handleContainerInput(menu.containerId, sourceSlot, 0,
			ContainerInput.PICKUP, client.player);
		if (menu.getCarried().isEmpty()) {
			// 服务端尚未确认/拒绝本次点击：保持原状，下一轮再试。
			return false;
		}
		client.gameMode.handleContainerInput(menu.containerId, targetSlot, 0,
			ContainerInput.PICKUP, client.player);
		if (!menu.getCarried().isEmpty()) {
			// 目标格拒绝接收（插件限制等）：把物品放回来源格，避免长期挂在光标上。
			client.gameMode.handleContainerInput(menu.containerId, sourceSlot, 0,
				ContainerInput.PICKUP, client.player);
			return false;
		}
		return true;
	}

	private static int menuSlotId(AbstractContainerMenu menu, Inventory inventory, int index) {
		for (Slot slot : menu.slots) {
			if (slot.container == inventory && slot.getContainerSlot() == index) {
				return slot.index;
			}
		}
		return -1;
	}

	// 物品签名匹配：物品 ID 一致且组件一致（收藏时已把数量归一为 1）。
	private static boolean matches(ItemStack stack, FavoritesStorage.ItemFavorite favorite) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (id == null || !id.toString().equals(favorite.itemId())) {
			return false;
		}
		// 缺少完整物品数据时（旧记录/主菜单下序列化失败）退化为只比较物品 ID。
		if (favorite.data() == null || favorite.data().isBlank()) {
			return true;
		}
		ItemStack cached = cachedGhostStack(favorite);
		if (cached.isEmpty()) {
			// 解码失败（注册表变化/数据损坏）时退化为只比较物品 ID，保持锁定而不是静默解锁。
			return true;
		}
		return ItemStack.isSameItemSameComponents(stack, cached);
	}

	// 签名匹配用已解析物品：直接返回缓存实例，渲染帧匹配不复制 ItemStack。
	// 调用方不得修改返回值。
	private static ItemStack cachedGhostStack(FavoritesStorage.ItemFavorite favorite) {
		GhostCache cached = GHOST_CACHE.get(favorite.slot());
		if (cached != null && cached.matches(favorite)) {
			return cached.stack();
		}
		ItemStack decoded = decodeStack(favorite.data());
		GHOST_CACHE.put(favorite.slot(), new GhostCache(favorite.itemId(), favorite.data(), decoded));
		return decoded;
	}

	// 绘制用虚影物品（数量为 1，调用方按需设置数量）：每次返回副本。
	private static ItemStack ghostOf(FavoritesStorage.ItemFavorite favorite) {
		return cachedGhostStack(favorite).copy();
	}

	private static String encodeStack(ItemStack stack) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return null;
		}
		RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE,
			client.level.registryAccess());
		return ItemStack.CODEC.encodeStart(ops, stack.copyWithCount(1))
			.result()
			.map(GSON::toJson)
			.orElse(null);
	}

	private static ItemStack decodeStack(String data) {
		if (data == null || data.isBlank()) {
			return ItemStack.EMPTY;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return ItemStack.EMPTY;
		}
		try {
			JsonElement json = JsonParser.parseString(data);
			RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE,
				client.level.registryAccess());
			return ItemStack.CODEC.parse(ops, json).result().orElse(ItemStack.EMPTY);
		} catch (RuntimeException e) {
			return ItemStack.EMPTY;
		}
	}

	private static boolean isControlDown() {
		return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
			|| InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
	}
}
