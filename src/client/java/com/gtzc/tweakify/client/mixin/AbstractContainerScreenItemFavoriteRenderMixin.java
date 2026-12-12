package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ItemFavoriteService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 背包物品收藏的槽位显示：在物品之后绘制左上角收藏星与死亡后的变暗物品虚影。
 *
 * <p>注入 {@code extractSlot} 的末尾，槽位坐标已由原版算好，星标与物品同帧提取，
 * 不需要额外遍历槽位列表。
 */
@Mixin(AbstractContainerScreen.class)
public class AbstractContainerScreenItemFavoriteRenderMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_RENDER_PROBE = new AtomicBoolean();

	@Inject(method = "extractSlot", at = @At("TAIL"), require = 0)
	private void tweakify$renderItemFavorite(GuiGraphicsExtractor gui, Slot slot,
											 int mouseX, int mouseY, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_RENDER_PROBE, "itemFavoriteSlotRender");
		ItemFavoriteService.renderSlotDecorations(gui, slot, mouseX, mouseY);
	}
}
