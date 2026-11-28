package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 隐藏左上角提示弹窗：教学提示、进度达成与配方解锁三类可分别关闭。
 *
 * <p>只拦截对应的 Toast 类型；系统提示与其它模组的弹窗保持原版。
 * 三个开关默认关闭，探针放在配置判断之前，用于确认钩子仍然生效。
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

	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$skipAdvancementToast(Toast toast, CallbackInfo ci) {
		HookProbe.markOnce("hideAdvancementToasts");
		if (TweakifyMod.config().modified.hideAdvancementToasts && toast instanceof AdvancementToast) {
			ci.cancel();
		}
	}

	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$skipRecipeToast(Toast toast, CallbackInfo ci) {
		HookProbe.markOnce("hideRecipeToasts");
		if (TweakifyMod.config().modified.hideRecipeToasts && toast instanceof RecipeToast) {
			ci.cancel();
		}
	}
}
