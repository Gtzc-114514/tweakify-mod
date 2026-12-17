package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerSkin;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Locale;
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

	// 单条消息的全部附加状态：合并成一个对象，渲染每帧只查一次表。
	// baseText 缓存原始纯文本：压缩比较高频执行，避免反复拼接 Component 字符串。
	// 两个时间戳字符串在首次可见时格式化并缓存：同一行每帧都会绘制，
	// 不能每帧重建 Instant/ZonedDateTime（聊天区每帧数十次格式化会成为分配热点）。
	private static final class MessageState {
		private final long receivedAt;
		private final int repeats;
		private final Component baseContent;
		private final String baseText;
		private final UUID sender;
		private String shortStamp;
		private String fullStamp;
		// 字形序列缓存：GuiGraphicsExtractor.text(String) 每次调用都会重新做
		// FormattedText.of + Language.getVisualOrder，聊天行每帧都要画时间戳，必须缓存。
		private FormattedCharSequence shortStampText;
		private FormattedCharSequence fullStampText;

		private MessageState(long receivedAt, int repeats, Component baseContent, String baseText, UUID sender) {
			this.receivedAt = receivedAt;
			this.repeats = repeats;
			this.baseContent = baseContent;
			this.baseText = baseText;
			this.sender = sender;
		}

		private MessageState withSender(UUID sender) {
			return new MessageState(this.receivedAt, this.repeats, this.baseContent, this.baseText, sender);
		}

		private long receivedAt() {
			return this.receivedAt;
		}

		private int repeats() {
			return this.repeats;
		}

		private Component baseContent() {
			return this.baseContent;
		}

		private String baseText() {
			return this.baseText;
		}

		private UUID sender() {
			return this.sender;
		}

		private String stamp(boolean full) {
			String cached = full ? this.fullStamp : this.shortStamp;
			if (cached == null) {
				cached = formatTimestamp(this.receivedAt, full);
				if (full) {
					this.fullStamp = cached;
				} else {
					this.shortStamp = cached;
				}
			}
			return cached;
		}

		// 时间戳字形序列：首次绘制时按当前语言做一次视觉顺序转换。
		private FormattedCharSequence stampText(boolean full) {
			FormattedCharSequence cached = full ? this.fullStampText : this.shortStampText;
			if (cached == null) {
				cached = Language.getInstance().getVisualOrder(FormattedText.of(stamp(full)));
				if (full) {
					this.fullStampText = cached;
				} else {
					this.shortStampText = cached;
				}
			}
			return cached;
		}

		private void clearStamps() {
			this.shortStamp = null;
			this.fullStamp = null;
			this.shortStampText = null;
			this.fullStampText = null;
		}

		// 语言变化只丢弃字形序列，保留已格式化的时间戳字符串。
		private void clearStampTexts() {
			this.shortStampText = null;
			this.fullStampText = null;
		}
	}

	private static final Map<GuiMessage, MessageState> STATES = new IdentityHashMap<>();

	// 系统时区在长会话中可能被修改（或跨夏令时）：每秒最多检查一次，变化时丢弃全部时间戳缓存。
	private static final long ZONE_CHECK_INTERVAL_MILLIS = 1000L;
	private static ZoneId cachedZone;
	private static long zoneCheckedAtMillis;

	// 时间戳列宽按字体与格式缓存；资源重载（含纯字体包）会替换 Language 实例，
	// 宽度依赖真实字形，因此与序列一起随该实例失效。
	private static Font cachedTimestampFont;
	private static boolean cachedTimestampFull;
	private static int cachedTimestampWidth = -1;
	// 资源重载纪元：Language 实例每次客户端资源重载都会无条件更换；
	// 字形序列（bidi 方向）与列宽（字形宽度）都依赖它，不能只看 Font 实例（Font 是 final 字段）。
	private static Object cachedStampLanguage;

	// 聊天包处理与消息入列可能隔着原版聊天延迟队列：用 FIFO 队列保存待入列玩家消息的
	// 发送者、原文与签名，入列时按签名或原文匹配，避免单槽字段在延迟期间被新消息覆盖。
	private static final long PENDING_TTL_MILLIS = 60_000L;
	private static final int PENDING_LIMIT = 256;
	private static final Deque<PendingMessage> PENDING_MESSAGES = new ArrayDeque<>();

	public record PendingMessage(UUID sender, String rawContent, MessageSignature signature,
			String expectedLine, long timestamp, boolean verified) {
	}

	// 压缩后待重建显示行：高频重复时合并到下一 tick 统一重建，避免每条重复都全量重算。
	private static boolean refreshPending;

	// 左侧装饰列宽度：渲染入口每帧写入，文本右移注入点读取。
	private static volatile int decorWidth;

	private ChatBetterState() {
	}

	// ---- 发送者：ClientPacketListener 在聊天包处理前调用 ----

	public static synchronized void queuePendingMessage(UUID sender, String rawContent, MessageSignature signature) {
		queuePendingMessage(sender, rawContent, signature, null, true);
	}

	public static synchronized void queuePendingMessage(UUID sender, String rawContent, MessageSignature signature,
			String expectedLine, boolean verified) {
		long now = System.currentTimeMillis();
		prunePendingMessages(now);
		while (PENDING_MESSAGES.size() >= PENDING_LIMIT) {
			PENDING_MESSAGES.pollFirst();
		}
		PENDING_MESSAGES.addLast(new PendingMessage(sender, rawContent, signature, expectedLine, now, verified));
	}

	public static synchronized PendingMessage peekPendingMessage() {
		prunePendingMessages(System.currentTimeMillis());
		return PENDING_MESSAGES.peekFirst();
	}

	// 按聊天签名（有签名消息）或装饰后完整行/尾部边界匹配（无签名/伪装聊天）查找待入列元数据；
	// 无签名时从最新条目向前找且跳过带签名的条目，避免命中被丢弃旧消息的残留条目；
	// 不消费队列，避免非协议消息或未命中消息把其它发送者元数据消耗掉。
	public static synchronized PendingMessage selectPendingMessage(Component content, MessageSignature signature) {
		prunePendingMessages(System.currentTimeMillis());
		if (PENDING_MESSAGES.isEmpty()) {
			return null;
		}
		if (signature != null) {
			for (PendingMessage message : PENDING_MESSAGES) {
				if (signature.equals(message.signature())) {
					return message;
				}
			}
			return null;
		}
		String visible = content.getString();
		for (PendingMessage message : PENDING_MESSAGES) {
			if (message.signature() != null || message.rawContent() == null) {
				continue;
			}
			if (message.expectedLine() != null && visible.equals(message.expectedLine())) {
				return message;
			}
		}
		for (var iterator = PENDING_MESSAGES.descendingIterator(); iterator.hasNext(); ) {
			PendingMessage message = iterator.next();
			if (message.signature() != null || message.rawContent() == null || message.expectedLine() != null) {
				continue;
			}
			if (matchesUnsignedContent(visible, message.rawContent())) {
				return message;
			}
		}
		return null;
	}

	// 无签名消息的匹配：优先整行相等，或装饰前缀（如 <Name> ）后以原文结尾；
	// 要求原文前是分隔边界，避免短原文在长原文中间或跨词尾误命中。
	static boolean matchesUnsignedContent(String visible, String rawContent) {
		if (visible == null || rawContent == null || rawContent.isEmpty()) {
			return false;
		}
		if (visible.equals(rawContent)) {
			return true;
		}
		if (!visible.endsWith(rawContent)) {
			return false;
		}
		int boundary = visible.length() - rawContent.length();
		if (boundary <= 0) {
			return false;
		}
		char before = visible.charAt(boundary - 1);
		return Character.isWhitespace(before) || before == '>' || before == ']' || before == ')'
			|| before == ':' || before == '|';
	}

	// 消费指定待入列条目及其之前的已被屏蔽/过滤旧条目。
	public static synchronized boolean consumePendingMessage(PendingMessage selected) {
		if (selected == null) {
			return false;
		}
		prunePendingMessages(System.currentTimeMillis());
		boolean present = false;
		for (PendingMessage message : PENDING_MESSAGES) {
			if (message == selected) {
				present = true;
				break;
			}
		}
		if (!present) {
			return false;
		}
		while (!PENDING_MESSAGES.isEmpty()) {
			PendingMessage polled = PENDING_MESSAGES.pollFirst();
			if (polled == selected) {
				return true;
			}
		}
		return false;
	}

	// 消息入列完成时消费匹配的待入列条目；替换消息重投递时队首为合成发送者条目（原文为 null）。
	public static synchronized UUID consumePendingSenderForMessage(Component content, MessageSignature signature) {
		prunePendingMessages(System.currentTimeMillis());
		if (PENDING_MESSAGES.isEmpty()) {
			return null;
		}
		PendingMessage front = PENDING_MESSAGES.peekFirst();
		if (front.rawContent() == null) {
			PENDING_MESSAGES.pollFirst();
			return front.sender();
		}
		PendingMessage selected = selectPendingMessage(content, signature);
		if (selected == null) {
			return null;
		}
		while (!PENDING_MESSAGES.isEmpty()) {
			PendingMessage polled = PENDING_MESSAGES.pollFirst();
			if (polled == selected) {
				return polled.sender();
			}
		}
		return null;
	}

	// 伪装聊天显示名反查玩家：只接受完整相等或带非名称字符边界的后缀匹配，不做任意子串猜测。
	public static String resolveDisguisedPlayerName(String displayName, Collection<String> onlineNames) {
		if (displayName == null || onlineNames == null) {
			return null;
		}
		String trimmed = displayName.strip();
		if (trimmed.isEmpty()) {
			return null;
		}
		String lowerDisplay = trimmed.toLowerCase(Locale.ROOT);
		String best = null;
		for (String name : onlineNames) {
			if (name == null || name.isEmpty()) {
				continue;
			}
			String lowerName = name.toLowerCase(Locale.ROOT);
			if (lowerDisplay.equals(lowerName)) {
				return name;
			}
			if (!lowerDisplay.endsWith(lowerName)) {
				continue;
			}
			int boundary = lowerDisplay.length() - lowerName.length();
			if (boundary <= 0 || !isNameBoundary(lowerDisplay.charAt(boundary - 1))) {
				continue;
			}
			if (best == null || name.length() > best.length()) {
				best = name;
			}
		}
		return best;
	}

	private static boolean isNameBoundary(char value) {
		return !Character.isLetterOrDigit(value) && value != '_' && value != '.' && value != '-';
	}

	// 替换消息重投递时恢复发送者（rawContent 为 null 的合成条目不再参与协议解析）。
	public static synchronized void pushPendingSenderFront(UUID sender) {
		PENDING_MESSAGES.addFirst(new PendingMessage(sender, null, null, null, System.currentTimeMillis(), true));
	}

	public static synchronized boolean consumePendingSenderIfFront(UUID sender) {
		PendingMessage message = PENDING_MESSAGES.peekFirst();
		if (message != null && message.rawContent() == null && sender != null
			&& sender.equals(message.sender())) {
			PENDING_MESSAGES.pollFirst();
			return true;
		}
		return false;
	}

	private static void prunePendingMessages(long now) {
		while (!PENDING_MESSAGES.isEmpty()
			&& now - PENDING_MESSAGES.peekFirst().timestamp() > PENDING_TTL_MILLIS) {
			PENDING_MESSAGES.pollFirst();
		}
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

	// 时间戳列宽：按字体/格式缓存，但资源重载后必须重测（字体包会改变字形宽度）。
	public static int timestampWidth(Font font, boolean full) {
		ensureStampLanguage();
		if (font == cachedTimestampFont && full == cachedTimestampFull && cachedTimestampWidth >= 0) {
			return cachedTimestampWidth;
		}
		int width = font.width(sampleTimestamp(full));
		cachedTimestampFont = font;
		cachedTimestampFull = full;
		cachedTimestampWidth = width;
		return width;
	}

	// 时间戳字形序列：自带语言/资源包检查，不依赖调用方先调 beginFrame()。
	public static FormattedCharSequence timestampSequence(GuiMessage message, boolean full) {
		MessageState state = STATES.get(message);
		if (state == null) {
			return null;
		}
		ensureStampLanguage();
		return state.stampText(full);
	}

	// 渲染帧入口：时区每秒检查一次，并处理语言/资源包变更。
	public static void beginFrame() {
		refreshZoneIfChanged();
		ensureStampLanguage();
	}

	// 语言或资源包变化（Language 实例替换）时：丢掉字形序列，并让列宽下次重新测量。
	private static void ensureStampLanguage() {
		Object language = Language.getInstance();
		if (language == cachedStampLanguage) {
			return;
		}
		cachedStampLanguage = language;
		cachedTimestampWidth = -1;
		for (MessageState state : STATES.values()) {
			state.clearStampTexts();
		}
	}

	// 时区变化检测：1 秒最多读一次系统时区；变化时让已缓存的时间戳文本整体失效。
	private static void refreshZoneIfChanged() {
		long now = System.currentTimeMillis();
		if (cachedZone != null && now - zoneCheckedAtMillis < ZONE_CHECK_INTERVAL_MILLIS) {
			return;
		}
		zoneCheckedAtMillis = now;
		ZoneId zone = ZoneId.systemDefault();
		if (zone.equals(cachedZone)) {
			return;
		}
		cachedZone = zone;
		for (MessageState state : STATES.values()) {
			state.clearStamps();
		}
	}

	// 纯格式化：epoch 毫秒 → [HH:mm:ss] / [HH:mm]。
	public static String formatTimestamp(long epochMillis, boolean full) {
		ZoneId zone = cachedZone != null ? cachedZone : ZoneId.systemDefault();
		DateTimeFormatter formatter = full ? FULL_FORMAT : SHORT_FORMAT;
		return "[" + formatter.format(Instant.ofEpochMilli(epochMillis).atZone(zone)) + "]";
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
			? timestampWidth(font, isFullFormat(functions.chatTimestampFormat)) : 0;
		return decorWidth(functions.chatTimestamp, timestampWidth, functions.chatHeads);
	}

	// ---- 整体上移 ----

	// 原版聊天底边留白（像素），与 ChatComponent.BOTTOM_MARGIN 保持一致。
	public static final int CHAT_BOTTOM_MARGIN = 40;

	// 当前配置下的上移量：更好的聊天框关闭或数值非法时按 0（原版位置）处理。
	public static int chatRaise(FunctionConfig functions) {
		if (functions == null || !functions.betterChat) {
			return 0;
		}
		return Mth.clamp(functions.chatRaise,
			TweakifyModConfig.MIN_CHAT_RAISE, TweakifyModConfig.MAX_CHAT_RAISE);
	}

	// 聊天坐标系中的底边：与 ChatComponent 的 (screenHeight - 40) / scale 一致，再减去上移量。
	// 上移量按屏幕像素计，先减后除缩放，改聊天缩放时上移距离不变。
	public static int chatBottom(int screenHeight, double scale, int raise) {
		int margin = CHAT_BOTTOM_MARGIN + Math.max(0, raise);
		return Mth.floor((float) (screenHeight - margin) / (float) scale);
	}

	public static boolean isFullFormat(String format) {
		return !TweakifyModConfig.CHAT_TIMESTAMP_FORMAT_SHORT.equals(format);
	}

	// 清空聊天或断线时释放全部状态。
	public static void clear() {
		STATES.clear();
		PENDING_MESSAGES.clear();
		refreshPending = false;
	}
}
