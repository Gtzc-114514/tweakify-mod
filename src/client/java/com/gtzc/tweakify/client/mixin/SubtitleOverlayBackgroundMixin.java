package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.SubtitleOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 禁用字幕背景：方向字幕条不再绘制半透明底。
 *
 * <p>每条字幕的背景都取 {@code Options.getBackgroundColor(0.8f)}，
 * 只在这个方法里把颜色替换为全透明，字幕文字与方向箭头保持原版。
 */
@Mixin(SubtitleOverlay.class)
public class SubtitleOverlayBackgroundMixin {
	// 每帧渲染路径：用 AtomicBoolean 重载，标记后只剩一次 volatile 读。
	@Unique
	private static final AtomicBoolean TWEAKIFY$SUBTITLE_BACKGROUND_PROBE = new AtomicBoolean();

	@Redirect(method = "extractRenderState", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getBackgroundColor(F)I"))
	private int tweakify$disableSubtitleBackground(Options options, float alpha) {
		HookProbe.markOnce(TWEAKIFY$SUBTITLE_BACKGROUND_PROBE, "disableSubtitleBackground");
		if (TweakifyMod.config().modified.disableSubtitleBackground) {
			return 0;
		}
		return options.getBackgroundColor(alpha);
	}
}
