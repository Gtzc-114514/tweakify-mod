package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ItemFavoriteService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 收藏星与死亡虚影的 HUD 快捷栏显示：不打开背包也能看到收藏状态。
 *
 * <p>在 {@code Hud.extractItemHotbar} 末尾按原版快捷栏物品坐标补画：
 * 槽位 x = guiWidth/2 - 90 + slot*20 + 2，物品 y = guiHeight - 16 - 3（与 26.3 字节码一致）。
 * 槽位索引固定 0–8，与背包收藏共用同一份收藏数据与签名匹配规则。
 */
@Mixin(Hud.class)
public class HudItemFavoriteMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_HUD_PROBE = new AtomicBoolean();

	@Shadow
	private Player getCameraPlayer() {
		throw new AssertionError();
	}

	@Inject(method = "extractItemHotbar", at = @At("TAIL"), require = 0)
	private void tweakify$renderHotbarFavorites(GuiGraphicsExtractor gui, DeltaTracker delta,
												CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_HUD_PROBE, "itemFavoriteHudHotbar");
		Minecraft client = Minecraft.getInstance();
		// 打开任意界面时改由容器槽位绘制：HUD 快捷栏仍可能作为背景渲染，
		// 跳过可避免与背包热键栏重复，也避免光标物品与虚影坐标重合时被一起压暗。
		if (client.gui.screen() != null) {
			return;
		}
		Player player = this.getCameraPlayer();
		// 只对本地玩家显示：回放/自由视角使用其他玩家模型时不把本地收藏画到别人的快捷栏上。
		if (player == null || player != client.player || player.isSpectator()) {
			return;
		}
		Inventory inventory = player.getInventory();
		int startX = gui.guiWidth() / 2 - 88;
		int y = gui.guiHeight() - 19;
		for (int slot = 0; slot < 9; slot++) {
			ItemStack stack = inventory.getItem(slot);
			ItemFavoriteService.renderHudSlotDecorations(gui, slot, stack, startX + slot * 20, y);
		}
	}
}
