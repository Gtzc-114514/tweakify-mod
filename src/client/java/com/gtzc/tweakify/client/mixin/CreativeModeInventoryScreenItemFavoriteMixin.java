package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ItemFavoriteService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 背包物品收藏（创造模式物品栏）：与普通容器同一套收藏/锁定规则。
 *
 * <p>创造模式界面覆写了 {@code slotClicked} 且不调用 super，因此需要单独注入。
 * 锁定后物品无法拿起，也就无法拖进垃圾桶槽；垃圾桶槽的 Shift+点击在原版会
 * 直接清空全部背包槽（含锁定槽），这里改为逐槽复制原版清空、跳过收藏槽。
 */
@Mixin(CreativeModeInventoryScreen.class)
public class CreativeModeInventoryScreenItemFavoriteMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_CREATIVE_PROBE = new AtomicBoolean();

	@Shadow
	private Slot destroyItemSlot;

	@Inject(
		method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$handleItemFavoriteClick(Slot slot, int slotId, int mouseButton,
												  ContainerInput type, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_CREATIVE_PROBE, "itemFavoriteCreativeSlotClick");
		// 垃圾桶槽的 Shift+点击 = 清空全部背包槽：逐槽跳过收藏槽，保留收藏物品。
		if (type == ContainerInput.QUICK_MOVE && slot == this.destroyItemSlot
			&& ItemFavoriteService.hasProtectedStacks()) {
			tweakify$clearInventoryExceptFavorites();
			ci.cancel();
			return;
		}
		if (ItemFavoriteService.handleFavoriteToggle(slot, mouseButton, type)) {
			ci.cancel();
			return;
		}
		// 创造界面的 SWAP 会直接用物品栏物品覆盖快捷栏槽：目标槽被锁定时一并拦截。
		if (type == ContainerInput.SWAP && mouseButton >= 0 && mouseButton <= 8
			&& ItemFavoriteService.isLockedSlotIndex(mouseButton)) {
			ci.cancel();
			return;
		}
		// 双击收集的目标是光标栈（双击空槽时被点击槽为空）：按光标物品判定。
		if (type == ContainerInput.PICKUP_ALL
			&& ItemFavoriteService.shouldBlockPickupAll(
				((CreativeModeInventoryScreen) (Object) this).getMenu().getCarried())) {
			ci.cancel();
			return;
		}
		if (ItemFavoriteService.shouldBlockClick(slot)) {
			ci.cancel();
		}
	}

	// 复刻原版垃圾桶清空：逐个 InventoryMenu 槽位清空并同步给服务端，
	// 只跳过仍被收藏保护的槽位（含签名一致的物品与等待归位的空槽）。
	// 原版此分支不处理光标物品，这里同样保留光标。
	@Unique
	private void tweakify$clearInventoryExceptFavorites() {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.gameMode == null) {
			return;
		}
		InventoryMenu inventoryMenu = player.inventoryMenu;
		for (int i = 0; i < inventoryMenu.getItems().size(); i++) {
			if (ItemFavoriteService.isLockedMenuSlot(i)) {
				continue;
			}
			inventoryMenu.getSlot(i).set(ItemStack.EMPTY);
			client.gameMode.handleCreativeModeItemAdd(ItemStack.EMPTY, i);
		}
	}
}
