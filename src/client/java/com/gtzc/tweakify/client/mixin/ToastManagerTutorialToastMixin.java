package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 禁用教学提示弹窗：不再弹出“移动”“打开背包”“合成”等原版教程提示。
 *
 * <p>只拦截 {@link TutorialToast}，合成完成、进度达成等普通成就弹窗保持原版。
 */
@Mixin(ToastManager.class)
public class ToastManagerTutorialToastMixin {
	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$skipTutorialToast(Toast toast, CallbackInfo ci) {
		HookProbe.markOnce("disableTutorialToast");
		if (TweakifyMod.config().modified.disableTutorialToast && toast instanceof TutorialToast) {
			ci.cancel();
		}
	}
}
