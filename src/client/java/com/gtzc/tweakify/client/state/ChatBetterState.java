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
 * 更好的聊天框状态：消息接收时间、重复次数、原始内容、发送者与左侧装饰宽度。
 *
 * <p>每条消息只占一条状态记录（时间 + 次数 + 原始内容 + 发送者），
 * 压缩替换消息时整体迁移到新对象，清空聊天时释放。
 * 发送者在 {@code ClientPacketListener} 收到聊天包时暂存，
 * 由 {@code ChatComponent.addMessage} 写入对应消息。
 */
public final class ChatBetterState {
	// 头像尺寸（像素）：与 9px 行高对齐。
	public static final int HEAD_SIZE = 8;

	private static final DateTimeFormatter FULL_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final DateTimeFormatter SHORT_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

	// 单条消息的全部附加状态：合并成一个记录，渲染每帧只查一次表。
	// baseText 缓存原始纯文本：压缩比较高频执行，避免反复拼接 Component 字符串。
	private record MessageState(long receivedAt, int repeats, Component baseContent, String baseText, UUID sender) {
		MessageState withSender(UUID sender) {
			return new MessageState(this.receivedAt, this.repeats, this.baseContent, this.baseText, sender);
		}
	}

	private static final Map<GuiMessage, MessageState> STATES = new IdentityHashMap<>();

	// 聊天包处理与消息入列在同一线程：包处理前暂存发送者，入列时取走。
	private static UUID pendingSender;

	// 压缩后待重建显示行：高频重复时合并到下一 tick 统一重建，避免每条重复都全量重算。
	private static boolean refreshPending;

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
		if (sender == null) {
			return;
		}
		// 不依赖调用顺序：消息尚未记录时也补一条带发送者的状态。
		STATES.compute(message, (key, state) -> state == null
			? new MessageState(System.currentTimeMillis(), 1, message.content(),
				message.content().getString(), sender)
			: state.withSender(sender));
	}

	public static UUID senderOf(GuiMessage message) {
		MessageState state = STATES.get(message);
		return state == null ? null : state.sender();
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

	// ---- 接收时间与原始内容 ----

	public static void recordReceived(GuiMessage message) {
		// 裁剪后残留的旧条目很少；超过上限时整体清空，避免长会话无界增长。
		if (STATES.size() > 4096) {
			clear();
		}
		// 重复记录同一消息时保留原始内容、次数与发送者，只刷新接收时间（与原分表语义一致）。
		MessageState previous = STATES.get(message);
		STATES.put(message, new MessageState(System.currentTimeMillis(),
			previous == null ? 1 : previous.repeats(),
			previous == null ? message.content() : previous.baseContent(),
			previous == null ? message.content().getString() : previous.baseText(),
			previous == null ? null : previous.sender()));
	}

	public static String timestampOf(GuiMessage message, boolean full) {
		MessageState state = STATES.get(message);
		return state == null ? null : formatTimestamp(state.receivedAt(), full);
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
		MessageState state = STATES.get(message);
		return state == null ? 1 : state.repeats();
	}

	// 消息的原始内容（未附带重复次数后缀）。
	public static Component baseContentOf(GuiMessage message) {
		MessageState state = STATES.get(message);
		return state == null ? message.content() : state.baseContent();
	}

	// 消息的原始纯文本：压缩比较使用，避免反复拼接。
	public static String baseTextOf(GuiMessage message) {
		MessageState state = STATES.get(message);
		return state == null ? message.content().getString() : state.baseText();
	}

	// 压缩后的内容：始终基于原始内容重建，避免后缀层层累积。
	public static Component compactedContent(GuiMessage last, int count) {
		return baseContentOf(last).copy()
			.append(Component.literal(" (" + count + "x)").withStyle(ChatFormatting.GRAY));
	}

	// 消息被替换为压缩版本时迁移状态。
	public static void migrate(GuiMessage from, GuiMessage to, int repeats) {
		MessageState state = STATES.remove(from);
		if (state == null) {
			state = new MessageState(System.currentTimeMillis(), 1, from.content(),
				from.content().getString(), null);
		}
		STATES.put(to, new MessageState(state.receivedAt(), repeats, state.baseContent(),
			state.baseText(), state.sender()));
	}

	// ---- 显示行重建请求 ----

	// 压缩替换消息后标记重建，由 ChatComponent.tick 每 tick 最多刷新一次。
	public static void requestRefresh() {
		refreshPending = true;
	}

	public static boolean consumeRefreshRequest() {
		boolean pending = refreshPending;
		refreshPending = false;
		return pending;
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
		STATES.clear();
		pendingSender = null;
		refreshPending = false;
	}
}
