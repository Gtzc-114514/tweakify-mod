package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.util.HookProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（文本右移）：把聊天行文本的起始 x 增加左侧装饰列宽度，
 * 为时间戳与头像让出位置。两个绘制实现共用同一样式参数重载。
 */
@Mixin(targets = {
	"net.minecraft.client.gui.components.ChatComponent$DrawingBackgroundGraphicsAccess",
	"net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess"
})
public class ChatGraphicsTextShiftMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_TEXT_SHIFT_PROBE = new AtomicBoolean();

	@ModifyArg(method = "handleMessage", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/ActiveTextCollector;accept("
			+ "Lnet/minecraft/client/gui/TextAlignment;"
			+ "II"
			+ "Lnet/minecraft/client/gui/ActiveTextCollector$Parameters;"
			+ "Lnet/minecraft/util/FormattedCharSequence;)V"), index = 1, require = 0)
	private int tweakify$shiftText(int x) {
		HookProbe.markOnce(TWEAKIFY$CHAT_TEXT_SHIFT_PROBE, "chatTextShift");
		return x + ChatBetterState.decorWidth();
	}
}
