package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 禁用计分板背景：计分板侧边栏不再绘制半透明黑色底。
 *
 * <p>侧边栏的顶部外框与主体背景都取 {@code Options.getBackgroundColor(alpha)}，
 * 只在这个方法里把颜色替换为全透明，文字、分数与其它界面的背景保持原版。
 */
@Mixin(Hud.class)
public class HudScoreboardBackgroundMixin {
	// 每帧渲染路径：用 AtomicBoolean 重载，标记后只剩一次 volatile 读。
	@Unique
	private static final AtomicBoolean TWEAKIFY$SCOREBOARD_BACKGROUND_PROBE = new AtomicBoolean();

	@Redirect(method = "displayScoreboardSidebar", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getBackgroundColor(F)I"))
	private int tweakify$disableScoreboardBackground(Options options, float alpha) {
		HookProbe.markOnce(TWEAKIFY$SCOREBOARD_BACKGROUND_PROBE, "disableScoreboardBackground");
		if (TweakifyMod.config().modified.disableScoreboardBackground) {
			return 0;
		}
		return options.getBackgroundColor(alpha);
	}
}
