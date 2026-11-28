package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 禁用复述功能热键：Ctrl+B 不再切换复述（Narrator）状态。
 *
 * <p>原版在按键处理里先判断复述是否可用、热键是否启用，再进入切换逻辑；
 * 开启后把“可用”判定改为否，整段切换被跳过。设置里的复述选项与无障碍功能不受影响。
 */
@Mixin(KeyboardHandler.class)
public class KeyboardHandlerNarratorHotkeyMixin {
	@Redirect(method = "keyPress", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/GameNarrator;isActive()Z"))
	private boolean tweakify$disableNarratorHotkey(GameNarrator narrator) {
		HookProbe.markOnce("disableNarratorHotkey");
		return !TweakifyMod.config().modified.disableNarratorHotkey && narrator.isActive();
	}
}
