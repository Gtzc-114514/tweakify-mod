package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（头像发送者）：在客户端处理聊天包前暂存发送者，
 * 由 {@code ChatComponent.addMessage} 写入刚入列的消息，供渲染头像使用。
 *
 * <p>普通玩家聊天包直接带发送者 UUID；伪装聊天包从聊天类型名反查玩家。
 */
@Mixin(ClientPacketListener.class)
public abstract class ChatSenderMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_SENDER_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_SENDER_DISGUISED_PROBE = new AtomicBoolean();

	@Inject(method = "handlePlayerChat", at = @At("HEAD"), require = 0)
	private void tweakify$rememberPlayerChat(ClientboundPlayerChatPacket packet, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_SENDER_PROBE, "chatHeadsSender");
		ChatBetterState.setPendingSender(packet.sender());
	}

	@Inject(method = "handleDisguisedChat", at = @At("HEAD"), require = 0)
	private void tweakify$rememberDisguisedChat(ClientboundDisguisedChatPacket packet, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_SENDER_DISGUISED_PROBE, "chatHeadsSenderDisguised");
		String name = packet.chatType().name().getString();
		PlayerInfo info = ((ClientPacketListener) (Object) this).getPlayerInfo(name);
		ChatBetterState.setPendingSender(info == null ? null : info.getProfile().id());
	}
}
