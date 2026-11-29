package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.render.ChatDecorRenderer;
import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（渲染侧）：每帧刷新左侧装饰列宽度，并在原版聊天绘制完成后
 * 叠加时间戳与玩家头像。
 *
 * <p>文本右移由 {@code ChatGraphicsTextShiftMixin} 读取同一宽度完成；
 * 两个注入点都在原版渲染方法上，与原版进度条等叠加层互不影响。
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentDecorRenderMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_DECOR_PROBE = new AtomicBoolean();

	private static final String RENDER_METHOD = "extractRenderState("
		+ "Lnet/minecraft/client/gui/GuiGraphicsExtractor;"
		+ "Lnet/minecraft/client/gui/Font;"
		+ "III"
		+ "Lnet/minecraft/client/gui/components/ChatComponent$DisplayMode;"
		+ "Z)V";

	@Shadow
	private List<GuiMessage.Line> trimmedMessages;

	@Shadow
	private int chatScrollbarPos;

	@Shadow
	public abstract int getLinesPerPage();

	// 先于文本绘制设置装饰宽度：文本右移注入点每行读取该值。
	// 同时兜底消费压缩刷新请求：tick 注入失败时也能在渲染前重建显示行；
	// 正常路径下 tick 已消费，这里只剩一次布尔读。
	@Inject(method = RENDER_METHOD, at = @At("HEAD"))
	private void tweakify$updateDecorWidth(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX,
			int mouseY, ChatComponent.DisplayMode mode, boolean changeCursorOnInsertions, CallbackInfo ci) {
		if (ChatBetterState.consumeRefreshRequest()) {
			((ChatComponentAccessor) this).tweakify$refreshTrimmedMessages();
		}
		ChatBetterState.setDecorWidth(
			ChatBetterState.computeDecorWidth(font, TweakifyMod.config().functions));
	}

	// 原版绘制完成后叠加时间戳与头像。
	@Inject(method = RENDER_METHOD, at = @At("TAIL"), require = 0)
	private void tweakify$renderDecor(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX,
			int mouseY, ChatComponent.DisplayMode mode, boolean changeCursorOnInsertions, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_DECOR_PROBE, "chatDecor");
		ChatDecorRenderer.render(graphics, font, this.trimmedMessages, this.chatScrollbarPos,
			this.getLinesPerPage(), mode);
	}
}
