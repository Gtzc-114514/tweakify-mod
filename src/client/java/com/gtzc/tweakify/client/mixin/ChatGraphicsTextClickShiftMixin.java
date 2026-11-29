package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.util.HookProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（点击区域右移）：点击收集实现使用不带样式参数的 accept 重载，
 * 文本起始 x 同样增加左侧装饰列宽度，保证聊天界面打开时点击命中正确文字。
 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$ClickableTextOnlyGraphicsAccess")
public class ChatGraphicsTextClickShiftMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_TEXT_SHIFT_CLICK_PROBE = new AtomicBoolean();

	@ModifyArg(method = "handleMessage", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/ActiveTextCollector;accept("
			+ "Lnet/minecraft/client/gui/TextAlignment;"
			+ "II"
			+ "Lnet/minecraft/util/FormattedCharSequence;)V"), index = 1, require = 0)
	private int tweakify$shiftClickText(int x) {
		HookProbe.markOnce(TWEAKIFY$CHAT_TEXT_SHIFT_CLICK_PROBE, "chatTextShiftClick");
		return x + ChatBetterState.decorWidth();
	}
}
