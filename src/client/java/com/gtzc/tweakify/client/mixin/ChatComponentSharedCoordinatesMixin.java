package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.client.state.SharedCoordinatesService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 共享坐标（聊天消息侧）：只处理玩家来源、包含完整 {@code [CTP] ... [/CTP]} 协议段且真实发送者与协议身份一致的聊天消息；
 * 替换协议段后的消息按原 signature/source/tag 重新入列以保留头像与过滤标记，协议段前后的普通文字原样保留，
 * 与当前玩家无关或已被本地回执处理的协议消息直接隐藏。
 *
 * <p>替换后的本地消息不再带 [CTP] 标记，且合成发送者消息的原文为 null，重入时原样放行。
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentSharedCoordinatesMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$SHARED_COORDINATES_PROBE = new AtomicBoolean();

	@Shadow
	private void addMessage(Component content, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag) {
		throw new AssertionError();
	}

	@Inject(method = "addMessage", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$handleSharedCoordinates(Component content, MessageSignature signature,
			GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$SHARED_COORDINATES_PROBE, "sharedCoordinatesChat");
		if (source != GuiMessageSource.PLAYER) {
			return;
		}
		ChatBetterState.PendingMessage front = ChatBetterState.peekPendingMessage();
		if (front == null || front.rawContent() == null) {
			return;
		}
		ChatBetterState.PendingMessage pending = ChatBetterState.selectPendingMessage(content, signature);
		if (pending == null || pending.rawContent() == null || pending.sender() == null
			|| !pending.verified()) {
			return;
		}
		UUID senderId = pending.sender();
		String rawContent = pending.rawContent();
		Component replaced = SharedCoordinatesService.handleIncomingMessage(content, senderId, rawContent);
		if (replaced == content) {
			return;
		}
		ChatBetterState.consumePendingMessage(pending);
		ci.cancel();
		if (replaced != null) {
			ChatBetterState.pushPendingSenderFront(senderId);
			this.addMessage(replaced, signature, source, tag);
			// 若重投递在更早的 HEAD 注入处被取消（如重复消息压缩），清理合成元数据避免残留。
			ChatBetterState.consumePendingSenderIfFront(senderId);
		}
	}
}
