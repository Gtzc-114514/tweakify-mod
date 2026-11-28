package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.TitleScreen;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 禁用多人游戏警告：从标题界面进入多人游戏时不再显示安全警告屏幕。
 *
 * <p>原版按 {@code Options.skipMultiplayerWarning} 决定进入
 * {@code JoinMultiplayerScreen} 还是 {@code SafetyScreen}；
 * 开启后直接按“已阅读警告”处理，原版选项本身不被修改。
 */
@Mixin(TitleScreen.class)
public class TitleScreenMultiplayerWarningMixin {
	@Redirect(method = "lambda$createNormalMenuOptions$3", require = 0,
		at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/client/Options;skipMultiplayerWarning:Z"))
	private boolean tweakify$skipMultiplayerWarning(Options options) {
		HookProbe.markOnce("disableMultiplayerWarning");
		return options.skipMultiplayerWarning || TweakifyMod.config().modified.disableMultiplayerWarning;
	}
}
