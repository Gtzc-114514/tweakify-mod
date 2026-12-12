package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.render.GhostItemTint;
import com.gtzc.tweakify.util.HookProbe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 收藏虚影：只压暗物品纹理，不压暗槽位背景。
 *
 * <p>26.3 的物品先渲染进 {@code GuiItemAtlas}，再以 {@code BlitRenderState} 的 ARGB 颜色
 * 调制贴图（原版固定为白色 -1）。这里把虚影槽位对应的 blit 颜色改成灰色：
 * 物品纹理按其透明通道绘制，透明像素仍透明，因此槽位底纹、边框与其他格子完全不受影响。
 *
 * <p>目标方法是私有实现，26.3 内稳定；使用 require=0 + 探针：若其它 GUI 优化模组改写了该实现，
 * 功能静默失效但探针不会出现，不影响启动。
 */
@Mixin(GuiRenderer.class)
public class GuiRendererItemGhostTintMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_GHOST_TINT_PROBE = new AtomicBoolean();

	// 颜色参数在 BlitRenderState 构造器中的下标：pipeline, texture, pose, x0, y0, x1, y1,
	// u0, u1, v0, v1, color, scissorArea, bounds。
	// 直接重定向 NEW：处理器拿到构造器实参，可用 x0/y0 与虚影登记坐标比对。
	@Redirect(
		method = "submitBlitFromItemAtlas",
		at = @At(value = "NEW", target = "net/minecraft/client/renderer/state/gui/BlitRenderState"),
		require = 0)
	private BlitRenderState tweakify$tintGhostItem(RenderPipeline pipeline, TextureSetup textureSetup,
			Matrix3x2fc pose, int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1,
			int color, ScreenRectangle scissorArea, ScreenRectangle bounds) {
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_GHOST_TINT_PROBE, "itemFavoriteGhostTint");
		int tinted = GhostItemTint.tint(x0, y0, color);
		return new BlitRenderState(pipeline, textureSetup, pose, x0, y0, x1, y1,
			u0, u1, v0, v1, tinted, scissorArea, bounds);
	}
}
