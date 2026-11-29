package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 更好的聊天框状态：消息接收时间、重复次数、发送者与左侧装饰宽度。
 *
 * <p>时间以 {@link IdentityHashMap} 挂在消息对象上：压缩替换消息时迁移到新对象，
 * 清空聊天时整体释放。发送者在 {@code ClientPacketListener} 收到聊天包时暂存，
 * 由 {@code ChatComponent.addMessage} 写入对应消息。
 */
public final class ChatBetterState {
	// 头像尺寸（像素）：与 9px 行高对齐。
	public static final int HEAD_SIZE = 8;

	private static final DateTimeFormatter FULL_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final DateTimeFormatter SHORT_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

	private static final Map<GuiMessage, Long> RECEIVED_AT = new IdentityHashMap<>();
	private static final Map<GuiMessage, Integer> REPEATS = new IdentityHashMap<>();
	private static final Map<GuiMessage, Component> BASE_CONTENT = new IdentityHashMap<>();
	private static final Map<GuiMessage, UUID> SENDERS = new IdentityHashMap<>();

	// 聊天包处理与消息入列在同一线程：包处理前暂存发送者，入列时取走。
	private static UUID pendingSender;

	// 左侧装饰列宽度：渲染入口每帧写入，文本右移注入点读取。
	private static volatile int decorWidth;

	private ChatBetterState() {
	}

	// ---- 发送者：ClientPacketListener 在聊天包处理前调用 ----

	public static void setPendingSender(UUID sender) {
		pendingSender = sender;
	}

	public static UUID consumePendingSender() {
		UUID sender = pendingSender;
		pendingSender = null;
		return sender;
	}

	public static void recordSender(GuiMessage message, UUID sender) {
		if (sender != null) {
			SENDERS.put(message, sender);
		}
	}

	public static UUID senderOf(GuiMessage message) {
		return SENDERS.get(message);
	}

	// 按发送者找到玩家皮肤；离线/未知玩家返回 null（不画头像）。
	public static PlayerSkin skinOf(UUID sender) {
		if (sender == null) {
			return null;
		}
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return null;
		}
		PlayerInfo info = connection.getPlayerInfo(sender);
		return info == null ? null : info.getSkin();
	}

	// ---- 时间戳 ----

	public static void recordReceived(GuiMessage message) {
		// 裁剪后残留的旧条目很少；超过上限时整体清空，避免长会话无界增长。
		if (RECEIVED_AT.size() > 4096) {
			clear();
		}
		RECEIVED_AT.put(message, System.currentTimeMillis());
		// 原始内容单独保存：压缩比较与新后缀都基于它，不会把 (Nx) 后缀当成消息本体。
		BASE_CONTENT.putIfAbsent(message, message.content());
	}

	public static String timestampOf(GuiMessage message, boolean full) {
		Long receivedAt = RECEIVED_AT.get(message);
		return receivedAt == null ? null : formatTimestamp(receivedAt, full);
	}

	// 纯格式化：epoch 毫秒 → [HH:mm:ss] / [HH:mm]。
	public static String formatTimestamp(long epochMillis, boolean full) {
		DateTimeFormatter formatter = full ? FULL_FORMAT : SHORT_FORMAT;
		return "[" + formatter.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())) + "]";
	}

	// 测量用的等宽样本。
	public static String sampleTimestamp(boolean full) {
		return full ? "[00:00:00]" : "[00:00]";
	}

	// ---- 重复消息压缩 ----

	public static int repeats(GuiMessage message) {
		return REPEATS.getOrDefault(message, 1);
	}

	// 消息的原始内容（未附带重复次数后缀）。
	public static Component baseContentOf(GuiMessage message) {
		return BASE_CONTENT.getOrDefault(message, message.content());
	}

	// 压缩后的内容：始终基于原始内容重建，避免后缀层层累积。
	public static Component compactedContent(GuiMessage last, int count) {
		return baseContentOf(last).copy()
			.append(Component.literal(" (" + count + "x)").withStyle(ChatFormatting.GRAY));
	}

	// 消息被替换为压缩版本时迁移状态。
	public static void migrate(GuiMessage from, GuiMessage to, int repeats) {
		Long receivedAt = RECEIVED_AT.remove(from);
		if (receivedAt != null) {
			RECEIVED_AT.put(to, receivedAt);
		}
		REPEATS.remove(from);
		REPEATS.put(to, repeats);
		Component base = BASE_CONTENT.remove(from);
		BASE_CONTENT.put(to, base != null ? base : from.content());
		UUID sender = SENDERS.remove(from);
		if (sender != null) {
			SENDERS.put(to, sender);
		}
	}

	// ---- 装饰宽度 ----

	public static int decorWidth() {
		return decorWidth;
	}

	public static void setDecorWidth(int width) {
		decorWidth = width;
	}

	// 纯计算：时间戳列 + 头像列（含间隔）。
	public static int decorWidth(boolean timestamp, int timestampTextWidth, boolean heads) {
		int width = 0;
		if (timestamp) {
			width += timestampTextWidth + 2;
		}
		if (heads) {
			width += HEAD_SIZE + 2;
		}
		return width;
	}

	public static int computeDecorWidth(Font font, FunctionConfig functions) {
		if (!functions.betterChat) {
			return 0;
		}
		int timestampWidth = functions.chatTimestamp
			? font.width(sampleTimestamp(isFullFormat(functions.chatTimestampFormat))) : 0;
		return decorWidth(functions.chatTimestamp, timestampWidth, functions.chatHeads);
	}

	public static boolean isFullFormat(String format) {
		return !TweakifyModConfig.CHAT_TIMESTAMP_FORMAT_SHORT.equals(format);
	}

	// 清空聊天或断线时释放全部状态。
	public static void clear() {
		RECEIVED_AT.clear();
		REPEATS.clear();
		BASE_CONTENT.clear();
		SENDERS.clear();
		pendingSender = null;
	}
}
