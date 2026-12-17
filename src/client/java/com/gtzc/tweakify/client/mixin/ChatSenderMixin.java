package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（头像发送者）与共享坐标（真实发送者校验）：在客户端处理聊天包前
 * 把发送者 UUID、原始消息文本与签名压入待入列队列，由 {@code ChatComponent.addMessage}
 * 按顺序匹配使用；原版聊天延迟开启时多条消息也不会错配。
 *
 * <p>普通玩家聊天包直接带发送者 UUID 与签名；伪装聊天包从聊天类型显示名反查玩家，
 * 兼容带队伍/前缀装饰的显示名。
 */
@Mixin(ClientPacketListener.class)
public abstract class ChatSenderMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_SENDER_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_SENDER_DISGUISED_PROBE = new AtomicBoolean();

	private record DisguisedSender(PlayerInfo info, boolean verified) {
	}

	// 在 ensureRunningOnSameThread 之后入列：网络线程首次处理会抛异常跳过，主线程重放时只入列一次。
	@Inject(method = "handlePlayerChat", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
			+ "Lnet/minecraft/network/protocol/Packet;"
			+ "Lnet/minecraft/network/PacketListener;"
			+ "Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER), require = 0)
	private void tweakify$rememberPlayerChat(ClientboundPlayerChatPacket packet, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_SENDER_PROBE, "chatHeadsSender");
		if (packet.filterMask().isFullyFiltered()) {
			return;
		}
		String expectedLine = expectedPlayerChatLine(packet);
		if (expectedLine == null && packet.signature().isEmpty()) {
			return;
		}
		ChatBetterState.queuePendingMessage(packet.sender(), packet.body().content(),
			packet.signature().orElse(null), expectedLine, true);
	}

	@Inject(method = "handleDisguisedChat", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
			+ "Lnet/minecraft/network/protocol/Packet;"
			+ "Lnet/minecraft/network/PacketListener;"
			+ "Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER), require = 0)
	private void tweakify$rememberDisguisedChat(ClientboundDisguisedChatPacket packet, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_SENDER_DISGUISED_PROBE, "chatHeadsSenderDisguised");
		ClientPacketListener connection = (ClientPacketListener) (Object) this;
		DisguisedSender match = resolveDisguisedSender(connection, packet.chatType().name().getString());
		String expectedLine = null;
		try {
			expectedLine = packet.chatType().decorate(packet.message()).getString();
		} catch (RuntimeException ignored) {
		}
		ChatBetterState.queuePendingMessage(match == null ? null : match.info().getProfile().id(),
			packet.message().getString(), null, expectedLine, match != null && match.verified());
	}

	private static String expectedPlayerChatLine(ClientboundPlayerChatPacket packet) {
		try {
			boolean onlyShowSecure = Minecraft.getInstance().options.onlyShowSecureChat().get();
			if (onlyShowSecure && packet.signature().isEmpty()) {
				return null;
			}
			Component content;
			if (packet.filterMask().isEmpty()) {
				content = onlyShowSecure
					? Component.literal(packet.body().content())
					: packet.unsignedContent().orElseGet(() -> Component.literal(packet.body().content()));
			} else {
				content = packet.filterMask().applyWithFormatting(packet.body().content());
			}
			return content == null ? null : packet.chatType().decorate(content).getString();
		} catch (RuntimeException ignored) {
			return null;
		}
	}

	// 先按完整显示名查找（仅大小写完全一致时标为已验证）；显示名带队伍/前缀装饰时，
	// 只接受带名称边界的后缀匹配且不用于协议身份校验；无法确定玩家时返回 null。
	private static DisguisedSender resolveDisguisedSender(ClientPacketListener connection, String displayName) {
		if (displayName == null || displayName.isEmpty()) {
			return null;
		}
		String stripped = displayName.strip();
		PlayerInfo exact = connection.getPlayerInfoIgnoreCase(stripped);
		if (exact != null) {
			String canonical = exact.getProfile().name();
			boolean verified = canonical != null && canonical.equals(stripped);
			return new DisguisedSender(exact, verified);
		}
		List<String> names = new ArrayList<>();
		for (UUID id : connection.getOnlinePlayerIds()) {
			PlayerInfo info = connection.getPlayerInfo(id);
			if (info == null) {
				continue;
			}
			String name = info.getProfile().name();
			if (name != null && !name.isEmpty()) {
				names.add(name);
			}
		}
		String resolved = ChatBetterState.resolveDisguisedPlayerName(displayName, names);
		PlayerInfo info = resolved == null ? null : connection.getPlayerInfoIgnoreCase(resolved);
		return info == null ? null : new DisguisedSender(info, false);
	}
}
