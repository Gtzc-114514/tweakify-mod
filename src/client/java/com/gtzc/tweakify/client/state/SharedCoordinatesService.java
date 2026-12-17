package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 共享坐标（{@code {ctp}} / {@code /ctp}）：纯客户端聊天协议交互。
 *
 * <p>聊天框输入含 {@code {ctp}} 的文字（例如“我在{ctp}”）会把其中的 {ctp} 替换为
 * {@code [CTP] ... [/CTP]} 协议段并显示当前坐标，协议段前后的普通文字原样保留；
 * 管理员分享的坐标可被其他玩家点击请求传送，管理员在聊天栏点击接受/拒绝，
 * 接受后由管理员客户端执行原版 {@code /tp}（因此只有管理员能完成传送）。
 * 管理员也可以 {@code /ctp @玩家名} 邀请玩家传送到自己的位置，输入 {@code /ctp } 后
 * TAB 补全会给出选择器与在线玩家名。
 *
 * <p>协议不携带自报的管理员标志：接收端只处理真实发送者与协议身份一致的消息，
 * 管理员身份由集成服务端权限或本地可信管理员名单判断；邀请接受只提示管理员确认，
 * 不再自动执行传送。
 */
public final class SharedCoordinatesService {
	private static final String CHAT_PREFIX = "tweakify-mod.ctp.";
	private static final String SHARE_TRIGGER = "{ctp}";
	private static final int MAX_CHAT_LENGTH = 256;
	private static final List<String> TARGET_SELECTORS = List.of("@a", "@s");
	private static final long ADMIN_REFRESH_INTERVAL_MILLIS = 1000L;
	private static final int INVITE_SEND_INTERVAL_TICKS = 12;
	private static final int MAX_QUEUED_INVITES = 256;
	private static final Deque<PendingInviteSend> PENDING_INVITE_SENDS = new ArrayDeque<>();
	private static long lastAdminRefreshMillis;
	private static int inviteSendCooldown;

	private SharedCoordinatesService() {
	}

	// 断线或切换世界/服务器时清空待处理状态与可信管理员名单。
	public static void resetSession() {
		SharedCoordinatesSession.clear();
		lastAdminRefreshMillis = 0L;
		PENDING_INVITE_SENDS.clear();
		inviteSendCooldown = 0;
	}

	// ---- 客户端 tick / 事件入口 ----

	// 发送聊天前校验 {ctp} 展开后的长度；超过客户端聊天包上限时取消发送并提示。
	public static boolean allowOutgoingChat(String message) {
		if (message == null || !TweakifyMod.config().functions.sharedCoordinates
			|| !message.contains(SHARE_TRIGGER)) {
			return true;
		}
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null) {
			return true;
		}
		String encoded = SharedCoordinatesProtocol.encodeShare(playerName(player),
			player.getX(), player.getY(), player.getZ(), dimensionId(player));
		if (expandShareTriggers(message, encoded) != null) {
			return true;
		}
		player.sendSystemMessage(Component.translatable(CHAT_PREFIX + "error.message_too_long"));
		return false;
	}

	// 发送聊天前替换所有 {ctp}（可夹在文字中间，如“我在{ctp}”）；任何人都能发出，管理员身份由接收端自行判断。
	public static String modifyOutgoingChat(String message) {
		if (message == null || !TweakifyMod.config().functions.sharedCoordinates) {
			return message;
		}
		if (!message.contains(SHARE_TRIGGER)) {
			return message;
		}
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null) {
			return message;
		}
		String encoded = SharedCoordinatesProtocol.encodeShare(playerName(player),
			player.getX(), player.getY(), player.getZ(), dimensionId(player));
		String expanded = expandShareTriggers(message, encoded);
		return expanded == null ? message : expanded;
	}

	// 纯替换逻辑：保留前后普通文字，支持同一条消息里多次出现 {ctp}；展开后超过聊天包上限返回 null。
	static String expandShareTriggers(String message, String encodedShare) {
		if (message == null || encodedShare == null || !message.contains(SHARE_TRIGGER)) {
			return message;
		}
		String expanded = message.replace(SHARE_TRIGGER, encodedShare);
		return expanded.length() <= MAX_CHAT_LENGTH ? expanded : null;
	}

	// 收到的玩家聊天消息：基于已装饰/过滤的可见文本扫描协议段并要求发送者与协议身份一致；
	// 匹配的协议段替换为可点击界面，周围普通文字与原有样式保留，不匹配的普通聊天按原样放行。
	// 返回 null 表示隐藏该协议消息。
	public static Component handleIncomingMessage(Component original, UUID senderId, String rawContent) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer self = client.player;
		if (self == null || !TweakifyMod.config().functions.sharedCoordinates) {
			return original;
		}
		if (senderId == null || rawContent == null) {
			return original;
		}
		String senderName = resolveSenderName(client, self, senderId);
		if (senderName == null) {
			return original;
		}
		List<StyledSection> sections = new ArrayList<>();
		StringBuilder visibleBuilder = new StringBuilder();
		original.visit((style, text) -> {
			if (!text.isEmpty()) {
				sections.add(new StyledSection(style, text));
				visibleBuilder.append(text);
			}
			return Optional.empty();
		}, Style.EMPTY);
		String visibleText = visibleBuilder.toString();
		List<SharedCoordinatesProtocol.Token> tokens = SharedCoordinatesProtocol.findTokens(visibleText);
		if (tokens.isEmpty()) {
			Optional<SharedCoordinatesProtocol.Message> parsed = Optional.empty();
			if (visibleText.contains(rawContent)) {
				parsed = SharedCoordinatesProtocol.parse(rawContent);
			}
			if (parsed.isEmpty()) {
				parsed = SharedCoordinatesProtocol.parse(visibleText);
			}
			if (parsed.isEmpty()) {
				return original;
			}
			SharedCoordinatesProtocol.Message message = parsed.get();
			if (!message.name().equalsIgnoreCase(senderName)) {
				return original;
			}
			return dispatchIncoming(message, self, senderName);
		}
		MutableComponent rendered = Component.literal("");
		boolean handled = false;
		boolean visible = false;
		int cursor = 0;
		for (SharedCoordinatesProtocol.Token token : tokens) {
			SharedCoordinatesProtocol.Message message = token.message();
			if (!message.name().equalsIgnoreCase(senderName)) {
				continue;
			}
			if (token.start() > cursor) {
				appendVisibleRange(rendered, sections, cursor, token.start());
				visible = true;
			}
			Component replacement = dispatchIncoming(message, self, senderName);
			if (replacement != null) {
				rendered.append(replacement);
				visible = true;
			}
			cursor = token.end();
			handled = true;
		}
		if (!handled) {
			return original;
		}
		if (cursor < visibleText.length()) {
			appendVisibleRange(rendered, sections, cursor, visibleText.length());
			visible = true;
		}
		return visible ? rendered : null;
	}

	private record StyledSection(Style style, String text) {
	}

	// 按可见文本区间追加原组件对应的样式片段，避免重建时丢失发送者前缀/聊天类型样式。
	private static void appendVisibleRange(MutableComponent target, List<StyledSection> sections, int from, int to) {
		if (to <= from) {
			return;
		}
		int cursor = 0;
		for (StyledSection section : sections) {
			int length = section.text().length();
			int sectionStart = cursor;
			int sectionEnd = cursor + length;
			cursor = sectionEnd;
			int sliceStart = Math.max(from, sectionStart);
			int sliceEnd = Math.min(to, sectionEnd);
			if (sliceEnd <= sliceStart) {
				continue;
			}
			String piece = section.text().substring(sliceStart - sectionStart, sliceEnd - sectionStart);
			target.append(Component.literal(piece).withStyle(section.style()));
		}
	}

	private static String resolveSenderName(Minecraft client, LocalPlayer self, UUID senderId) {
		if (senderId.equals(self.getUUID())) {
			return playerName(self);
		}
		ClientPacketListener connection = client.getConnection();
		if (connection == null) {
			return null;
		}
		PlayerInfo info = connection.getPlayerInfo(senderId);
		return info == null ? null : info.getProfile().name();
	}

	private static Component dispatchIncoming(SharedCoordinatesProtocol.Message message,
			LocalPlayer self, String senderName) {
		String selfName = playerName(self);
		long now = System.currentTimeMillis();
		return switch (message.kind()) {
			case SHARE -> renderShare(message, self, selfName);
			case REQUEST -> {
				if (!message.other().equalsIgnoreCase(selfName) || !isAdmin(self)) {
					yield null;
				}
				yield renderRequest(message, selfName);
			}
			case ACCEPT -> {
				if (!message.other().equalsIgnoreCase(selfName)
					|| !SharedCoordinatesSession.consumePendingRequest(message.name(), now)) {
					yield null;
				}
				SharedCoordinatesSession.trustAdmin(message.name(), now);
				yield Component.translatable(CHAT_PREFIX + "chat.request_accepted", message.name())
					.withStyle(ChatFormatting.GREEN);
			}
			case DENY -> {
				if (!message.other().equalsIgnoreCase(selfName)
					|| !SharedCoordinatesSession.consumePendingRequest(message.name(), now)) {
					yield null;
				}
				SharedCoordinatesSession.trustAdmin(message.name(), now);
				yield Component.translatable(CHAT_PREFIX + "chat.request_denied", message.name())
					.withStyle(ChatFormatting.RED);
			}
			case INVITE -> {
				if (!message.other().equalsIgnoreCase(selfName)) {
					yield null;
				}
				SharedCoordinatesSession.rememberReceivedInvite(message.name(), message.x(), message.y(),
					message.z(), message.dimension(), now);
				yield renderInvite(message, self, selfName);
			}
			case INVITE_ACCEPT -> {
				if (!message.other().equalsIgnoreCase(selfName) || !isAdmin(self)
					|| !SharedCoordinatesSession.hasPendingInvite(message.name(), now)) {
					yield null;
				}
				yield renderInviteAcceptPrompt(message.name());
			}
			case INVITE_DENY -> {
				if (!message.other().equalsIgnoreCase(selfName) || !isAdmin(self)
					|| !SharedCoordinatesSession.consumePendingInvite(message.name(), now)) {
					yield null;
				}
				yield Component.translatable(CHAT_PREFIX + "chat.invite_denied_to_admin", message.name())
					.withStyle(ChatFormatting.RED);
			}
		};
	}

	// ---- 指令注册 ----

	public static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal("ctp")
			.executes(context -> {
				FabricClientCommandSource source = context.getSource();
				if (!TweakifyMod.config().functions.sharedCoordinates) {
					source.sendError(Component.translatable(CHAT_PREFIX + "error.disabled"));
					return 0;
				}
				if (!isAdmin(source.getPlayer())) {
					source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
					return 0;
				}
				source.sendError(Component.translatable(CHAT_PREFIX + "usage"));
				return 0;
			})
			.then(ClientCommands.argument("target", CtpTargetArgumentType.INSTANCE)
				.suggests(SharedCoordinatesService::suggestTargets)
				.executes(context -> invite(context.getSource(),
					StringArgumentType.getString(context, "target")))));
		dispatcher.register(ClientCommands.literal("tweakify_ctp")
			.then(ClientCommands.literal("request")
				.then(ClientCommands.argument("admin", StringArgumentType.word())
					.then(ClientCommands.argument("x", StringArgumentType.word())
						.then(ClientCommands.argument("y", StringArgumentType.word())
							.then(ClientCommands.argument("z", StringArgumentType.word())
								.then(ClientCommands.argument("dim", StringArgumentType.greedyString())
									.executes(context -> request(context.getSource(),
										arg(context, "admin"), arg(context, "x"), arg(context, "y"),
										arg(context, "z"), arg(context, "dim")))))))))
			.then(ClientCommands.literal("accept_req")
				.then(ClientCommands.argument("requester", StringArgumentType.word())
					.then(ClientCommands.argument("x", StringArgumentType.word())
						.then(ClientCommands.argument("y", StringArgumentType.word())
							.then(ClientCommands.argument("z", StringArgumentType.word())
								.then(ClientCommands.argument("dim", StringArgumentType.greedyString())
									.executes(context -> acceptRequest(context.getSource(),
										arg(context, "requester"), arg(context, "x"), arg(context, "y"),
										arg(context, "z"), arg(context, "dim")))))))))
			.then(ClientCommands.literal("deny_req")
				.then(ClientCommands.argument("requester", StringArgumentType.word())
					.executes(context -> denyRequest(context.getSource(), arg(context, "requester")))))
			.then(ClientCommands.literal("invite_accept")
				.then(ClientCommands.argument("admin", StringArgumentType.word())
					.then(ClientCommands.argument("x", StringArgumentType.word())
						.then(ClientCommands.argument("y", StringArgumentType.word())
							.then(ClientCommands.argument("z", StringArgumentType.word())
								.then(ClientCommands.argument("dim", StringArgumentType.greedyString())
									.executes(context -> acceptInvite(context.getSource(),
										arg(context, "admin"), arg(context, "x"), arg(context, "y"),
										arg(context, "z"), arg(context, "dim")))))))))
			.then(ClientCommands.literal("invite_deny")
				.then(ClientCommands.argument("admin", StringArgumentType.word())
					.executes(context -> denyInvite(context.getSource(), arg(context, "admin")))))
			.then(ClientCommands.literal("invite_confirm")
				.then(ClientCommands.argument("target", StringArgumentType.word())
					.executes(context -> confirmInvite(context.getSource(), arg(context, "target")))))
			.then(ClientCommands.literal("invite_ignore")
				.then(ClientCommands.argument("target", StringArgumentType.word())
					.executes(context -> ignoreInvite(context.getSource(), arg(context, "target"))))));
	}

	private static String arg(CommandContext<FabricClientCommandSource> context, String name) {
		return StringArgumentType.getString(context, name);
	}

	// /ctp 后的 TAB 补全：选择器与在线玩家名，按已输入前缀忽略大小写过滤。
	private static CompletableFuture<Suggestions> suggestTargets(CommandContext<FabricClientCommandSource> context,
			SuggestionsBuilder builder) {
		FabricClientCommandSource source = context.getSource();
		Minecraft client = source.getClient();
		ClientPacketListener connection = client == null ? null : client.getConnection();
		List<String> names = onlinePlayerNames(connection);
		for (String candidate : targetSuggestions(builder.getRemaining(), names)) {
			builder.suggest(candidate);
		}
		return builder.buildFuture();
	}

	private static List<String> onlinePlayerNames(ClientPacketListener connection) {
		List<String> names = new ArrayList<>();
		if (connection == null) {
			return names;
		}
		for (UUID id : connection.getOnlinePlayerIds()) {
			PlayerInfo info = connection.getPlayerInfo(id);
			if (info != null) {
				String name = info.getProfile().name();
				if (name != null && !name.isEmpty()) {
					names.add(name);
				}
			}
		}
		return names;
	}

	static List<String> targetSuggestions(String remaining, Collection<String> onlineNames) {
		String prefix = remaining == null ? "" : remaining;
		String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
		List<String> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		appendMatchingSuggestions(result, seen, TARGET_SELECTORS, lowerPrefix);
		if (onlineNames != null) {
			List<String> sortedNames = new ArrayList<>();
			for (String name : onlineNames) {
				if (name != null && !name.isEmpty()) {
					sortedNames.add(name);
				}
			}
			sortedNames.sort(String.CASE_INSENSITIVE_ORDER);
			boolean atPrefix = prefix.startsWith("@");
			for (String name : sortedNames) {
				appendMatchingSuggestions(result, seen, List.of(atPrefix ? "@" + name : name), lowerPrefix);
			}
		}
		return result;
	}

	private static void appendMatchingSuggestions(List<String> result, Set<String> seen, List<String> candidates,
			String lowerPrefix) {
		for (String candidate : candidates) {
			String lowerCandidate = candidate.toLowerCase(Locale.ROOT);
			if (!lowerCandidate.startsWith(lowerPrefix) || !seen.add(lowerCandidate)) {
				continue;
			}
			result.add(candidate);
		}
	}

	private static ClientPacketListener requireConnection(FabricClientCommandSource source) {
		ClientPacketListener connection = source.getClient().getConnection();
		if (connection == null) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.disconnected"));
		}
		return connection;
	}

	// ---- /ctp @玩家名：管理员邀请玩家传送到自己当前位置 ----

	enum InviteTargetStatus {
		OK,
		SELF,
		INVALID
	}

	record InviteTargetSelection(List<String> targets, InviteTargetStatus status) {
	}

	private record PendingInviteSend(FabricClientCommandSource source, ClientPacketListener connection,
			String adminName, String target, double x, double y, double z, String dimension, Component feedback) {
	}

	// 批量邀请按 tick 间隔逐条发送，避免同 tick 连续发包触发服务端聊天刷屏限流。
	public static void tickOutgoingInvites(Minecraft client) {
		tickOutgoingInvites(client, false);
	}

	private static void tickOutgoingInvites(Minecraft client, boolean force) {
		if (PENDING_INVITE_SENDS.isEmpty()) {
			inviteSendCooldown = 0;
			return;
		}
		if (!force) {
			if (inviteSendCooldown > 0) {
				inviteSendCooldown--;
				return;
			}
		}
		ClientPacketListener connection = client == null ? null : client.getConnection();
		while (!PENDING_INVITE_SENDS.isEmpty()) {
			PendingInviteSend send = PENDING_INVITE_SENDS.peekFirst();
			boolean valid = connection != null && send.connection() == connection
				&& send.source().getClient() != null
				&& send.source().getClient().getConnection() == connection;
			if (!valid) {
				PENDING_INVITE_SENDS.clear();
				inviteSendCooldown = 0;
				return;
			}
			PENDING_INVITE_SENDS.pollFirst();
			connection.sendChat(SharedCoordinatesProtocol.encodeInvite(send.adminName(), send.target(),
				send.x(), send.y(), send.z(), send.dimension()));
			SharedCoordinatesSession.addPendingInvite(send.target(), System.currentTimeMillis());
			send.source().sendFeedback(send.feedback());
			inviteSendCooldown = INVITE_SEND_INTERVAL_TICKS;
			return;
		}
	}

	static InviteTargetSelection selectInviteTargets(String rawTarget, String selfName,
			Collection<String> onlineNames) {
		String raw = rawTarget == null ? "" : rawTarget.trim();
		if (raw.isEmpty()) {
			return new InviteTargetSelection(List.of(), InviteTargetStatus.INVALID);
		}
		if (raw.equalsIgnoreCase("@s")) {
			return new InviteTargetSelection(List.of(), InviteTargetStatus.SELF);
		}
		List<String> names = new ArrayList<>();
		if (onlineNames != null) {
			for (String name : onlineNames) {
				if (name != null && !name.isEmpty()) {
					names.add(name);
				}
			}
		}
		if (raw.equalsIgnoreCase("@a")) {
			List<String> targets = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			for (String name : names) {
				if (name.equalsIgnoreCase(selfName) || !SharedCoordinatesProtocol.isValidName(name)) {
					continue;
				}
				if (seen.add(name.toLowerCase(Locale.ROOT))) {
					targets.add(name);
				}
			}
			targets.sort(String.CASE_INSENSITIVE_ORDER);
			return targets.isEmpty()
				? new InviteTargetSelection(List.of(), InviteTargetStatus.INVALID)
				: new InviteTargetSelection(List.copyOf(targets), InviteTargetStatus.OK);
		}
		String target = raw.startsWith("@") ? raw.substring(1) : raw;
		if (!SharedCoordinatesProtocol.isValidName(target)) {
			return new InviteTargetSelection(List.of(), InviteTargetStatus.INVALID);
		}
		if (selfName != null && target.equalsIgnoreCase(selfName)) {
			return new InviteTargetSelection(List.of(), InviteTargetStatus.SELF);
		}
		for (String name : names) {
			if (name.equalsIgnoreCase(target)) {
				return new InviteTargetSelection(List.of(name), InviteTargetStatus.OK);
			}
		}
		return new InviteTargetSelection(List.of(), InviteTargetStatus.INVALID);
	}

	static int invite(FabricClientCommandSource source, String rawTarget) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		if (!isAdmin(player)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		String selfName = playerName(player);
		InviteTargetSelection selection = selectInviteTargets(rawTarget, selfName,
			onlinePlayerNames(connection));
		if (selection.status() == InviteTargetStatus.SELF) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.self_target"));
			return 0;
		}
		if (selection.status() == InviteTargetStatus.INVALID) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.invalid_target",
				rawTarget == null ? "" : rawTarget));
			return 0;
		}
		boolean idle = PENDING_INVITE_SENDS.isEmpty();
		int queued = 0;
		for (String canonical : selection.targets()) {
			if (PENDING_INVITE_SENDS.size() >= MAX_QUEUED_INVITES) {
				break;
			}
			PENDING_INVITE_SENDS.addLast(new PendingInviteSend(source, connection, selfName, canonical,
				player.getX(), player.getY(), player.getZ(), dimensionId(player),
				Component.translatable(CHAT_PREFIX + "invite.sent", canonical)));
			queued++;
		}
		if (idle) {
			tickOutgoingInvites(source.getClient(), true);
		}
		return queued;
	}

	// ---- 点击坐标：发送传送请求 ----

	static int request(FabricClientCommandSource source, String adminName, String xs, String ys, String zs,
			String rawDimension) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		Coordinates coords = parseCoordinates(source, xs, ys, zs, rawDimension);
		if (coords == null) {
			return 0;
		}
		String admin;
		try {
			admin = SharedCoordinatesProtocol.checkedName(adminName);
		} catch (IllegalArgumentException exception) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.invalid_name"));
			return 0;
		}
		String selfName = playerName(player);
		if (admin.equals(selfName)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.self_target"));
			return 0;
		}
		if (!canRequestAdmin(player, admin)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.untrusted_admin"));
			return 0;
		}
		connection.sendChat(SharedCoordinatesProtocol.encodeRequest(
			selfName, admin, coords.x, coords.y, coords.z, coords.dimension));
		SharedCoordinatesSession.addPendingRequest(admin, System.currentTimeMillis());
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "request.sent", admin));
		return 1;
	}

	// ---- 管理员点击接受：执行 /tp 并回执 ----

	static int acceptRequest(FabricClientCommandSource source, String requester, String xs, String ys, String zs,
			String rawDimension) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		if (!isAdmin(player)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		Coordinates coords = parseCoordinates(source, xs, ys, zs, rawDimension);
		if (coords == null) {
			return 0;
		}
		String target = checkedRequester(source, requester);
		if (target == null) {
			return 0;
		}
		connection.sendCommand("execute in " + coords.dimension
			+ " run tp " + target + " " + SharedCoordinatesProtocol.formatCoordinate(coords.x)
			+ " " + SharedCoordinatesProtocol.formatCoordinate(coords.y)
			+ " " + SharedCoordinatesProtocol.formatCoordinate(coords.z));
		String selfName = playerName(player);
		connection.sendChat(SharedCoordinatesProtocol.encodeAccept(selfName, target));
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "request.accepted.feedback", target));
		return 1;
	}

	static int denyRequest(FabricClientCommandSource source, String requester) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		if (!isAdmin(player)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		String target = checkedRequester(source, requester);
		if (target == null) {
			return 0;
		}
		connection.sendChat(SharedCoordinatesProtocol.encodeDeny(playerName(player), target));
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "request.denied.feedback", target));
		return 1;
	}

	// ---- 被邀请者接受/拒绝邀请 ----

	static int acceptInvite(FabricClientCommandSource source, String adminName, String xs, String ys, String zs,
			String rawDimension) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		Coordinates coords = parseCoordinates(source, xs, ys, zs, rawDimension);
		if (coords == null) {
			return 0;
		}
		String admin = checkedRequester(source, adminName);
		if (admin == null) {
			return 0;
		}
		long now = System.currentTimeMillis();
		if (!SharedCoordinatesSession.consumeReceivedInvite(admin, coords.x, coords.y, coords.z,
			coords.dimension, now)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_invite"));
			return 0;
		}
		connection.sendChat(SharedCoordinatesProtocol.encodeInviteAccept(
			playerName(player), admin, coords.x, coords.y, coords.z, coords.dimension));
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "invite.accepted.feedback", admin));
		return 1;
	}

	static int denyInvite(FabricClientCommandSource source, String adminName) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		String admin = checkedRequester(source, adminName);
		if (admin == null) {
			return 0;
		}
		if (!SharedCoordinatesSession.consumeReceivedInvite(admin, System.currentTimeMillis())) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_invite"));
			return 0;
		}
		connection.sendChat(SharedCoordinatesProtocol.encodeInviteDeny(playerName(player), admin));
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "invite.denied.feedback", admin));
		return 1;
	}

	// ---- 管理员确认/忽略邀请接受：确认后才执行传送 ----

	static int confirmInvite(FabricClientCommandSource source, String targetName) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		if (!isAdmin(player)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		String target = checkedRequester(source, targetName);
		if (target == null) {
			return 0;
		}
		if (!SharedCoordinatesSession.consumePendingInvite(target, System.currentTimeMillis())) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_pending_invite"));
			return 0;
		}
		connection.sendCommand("execute in " + dimensionId(player)
			+ " run tp " + target + " "
			+ SharedCoordinatesProtocol.formatCoordinate(player.getX()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(player.getY()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(player.getZ()));
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "invite.confirmed.feedback", target));
		return 1;
	}

	static int ignoreInvite(FabricClientCommandSource source, String targetName) {
		LocalPlayer player = source.getPlayer();
		if (!featureEnabled(source)) {
			return 0;
		}
		if (!isAdmin(player)) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_permission"));
			return 0;
		}
		ClientPacketListener connection = requireConnection(source);
		if (connection == null) {
			return 0;
		}
		String target = checkedRequester(source, targetName);
		if (target == null) {
			return 0;
		}
		if (!SharedCoordinatesSession.consumePendingInvite(target, System.currentTimeMillis())) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.no_pending_invite"));
			return 0;
		}
		source.sendFeedback(Component.translatable(CHAT_PREFIX + "invite.ignored.feedback", target));
		return 1;
	}

	// ---- 渲染与工具 ----

	private static boolean featureEnabled(FabricClientCommandSource source) {
		if (TweakifyMod.config().functions.sharedCoordinates) {
			return true;
		}
		source.sendError(Component.translatable(CHAT_PREFIX + "error.disabled"));
		return false;
	}

	private static String checkedRequester(FabricClientCommandSource source, String name) {
		try {
			return SharedCoordinatesProtocol.checkedName(name);
		} catch (IllegalArgumentException exception) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.invalid_name"));
			return null;
		}
	}

	private record Coordinates(double x, double y, double z, String dimension) {
	}

	private static Coordinates parseCoordinates(FabricClientCommandSource source, String xs, String ys, String zs,
			String rawDimension) {
		try {
			double x = SharedCoordinatesProtocol.parseCoordinate(xs);
			double y = SharedCoordinatesProtocol.parseCoordinate(ys);
			double z = SharedCoordinatesProtocol.parseCoordinate(zs);
			String dimension = SharedCoordinatesProtocol.normalizeDimensionArgument(rawDimension);
			return new Coordinates(x, y, z, dimension);
		} catch (IllegalArgumentException exception) {
			source.sendError(Component.translatable(CHAT_PREFIX + "error.invalid_coordinates"));
			return null;
		}
	}

	public static boolean isAdmin(LocalPlayer player) {
		return player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	// 管理员身份校验：只使用服务端已同步给本地玩家的权限信息与本地可信管理员名单，
	// 不在客户端线程直接访问集成服务端的 PlayerList/权限数据。
	static boolean isTrustedAdmin(LocalPlayer self, String name) {
		if (self == null || name == null) {
			return false;
		}
		if (name.equalsIgnoreCase(playerName(self))) {
			return isAdmin(self);
		}
		refreshIntegratedAdmins(Minecraft.getInstance());
		return SharedCoordinatesSession.isTrustedAdmin(name, System.currentTimeMillis());
	}

	// 点击请求传送的权限：集成服务端按同步的管理员名单校验；专用服务器无法获取其他玩家权限，
	// 改为允许对合法发送者发起请求，由实际管理员客户端在收到请求后决定是否接受。
	static boolean canRequestAdmin(LocalPlayer self, String name) {
		if (self == null || name == null) {
			return false;
		}
		if (isTrustedAdmin(self, name)) {
			return true;
		}
		Minecraft client = Minecraft.getInstance();
		return client != null && client.getSingleplayerServer() == null;
	}

	// 集成服务端由服务端线程周期性同步管理员名单（带节流）；续期 TTL 并移除已离场/降权的管理员。
	public static void refreshIntegratedAdmins(Minecraft client) {
		if (client == null) {
			return;
		}
		var server = client.getSingleplayerServer();
		if (server == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastAdminRefreshMillis < ADMIN_REFRESH_INTERVAL_MILLIS) {
			return;
		}
		lastAdminRefreshMillis = now;
		try {
			server.executeIfPossible(() -> {
				try {
					List<String> admins = new ArrayList<>();
					for (ServerPlayer player : server.getPlayerList().getPlayers()) {
						if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
							admins.add(player.getScoreboardName());
						}
					}
					SharedCoordinatesSession.replaceIntegratedAdmins(admins, System.currentTimeMillis());
				} catch (RuntimeException ignored) {
				}
			});
		} catch (RuntimeException ignored) {
		}
	}

	private static String playerName(LocalPlayer player) {
		return player.getScoreboardName();
	}

	private static String dimensionId(LocalPlayer player) {
		return player.level().dimension().identifier().toString();
	}

	private static Component renderShare(SharedCoordinatesProtocol.Message message, LocalPlayer self,
			String selfName) {
		String coordsText = SharedCoordinatesProtocol.formatCoordinates(message.x(), message.y(), message.z());
		MutableComponent result = Component.literal("")
			.append(Component.translatable(CHAT_PREFIX + "chat.share_label").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(message.name()).withStyle(ChatFormatting.WHITE))
			.append(Component.literal(": ").withStyle(ChatFormatting.GRAY));
		MutableComponent coords = Component.literal(coordsText);
		// 只有可信管理员的坐标可点击请求传送；专用服务器无集成服务端权限数据时允许请求由管理员端确认。
		if (!message.name().equalsIgnoreCase(selfName) && canRequestAdmin(self, message.name())) {
			String command = "/tweakify_ctp request " + message.name() + " "
				+ SharedCoordinatesProtocol.formatCoordinate(message.x()) + " "
				+ SharedCoordinatesProtocol.formatCoordinate(message.y()) + " "
				+ SharedCoordinatesProtocol.formatCoordinate(message.z()) + " " + message.dimension();
			coords.withStyle(style -> style
				.withColor(ChatFormatting.AQUA)
				.withUnderlined(true)
				.withClickEvent(new ClickEvent.RunCommand(command))
				.withHoverEvent(new HoverEvent.ShowText(
					Component.translatable(CHAT_PREFIX + "chat.click_hint"))));
		} else {
			coords.withStyle(ChatFormatting.YELLOW);
		}
		result.append(coords)
			.append(Component.literal(" ").append(dimensionName(message.dimension()))
				.withStyle(ChatFormatting.DARK_GRAY));
		return result;
	}

	private static Component renderRequest(SharedCoordinatesProtocol.Message message, String selfName) {
		if (!message.other().equalsIgnoreCase(selfName)) {
			return null;
		}
		String coordsText = SharedCoordinatesProtocol.formatCoordinates(message.x(), message.y(), message.z());
		String accept = "/tweakify_ctp accept_req " + message.name() + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.x()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.y()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.z()) + " " + message.dimension();
		String deny = "/tweakify_ctp deny_req " + message.name();
		return Component.literal("")
			.append(Component.translatable(CHAT_PREFIX + "chat.request", message.name(), coordsText)
				.withStyle(ChatFormatting.GOLD))
			.append(Component.literal(" "))
			.append(button("chat.accept", ChatFormatting.GREEN, accept, "chat.accept_hint"))
			.append(Component.literal(" "))
			.append(button("chat.deny", ChatFormatting.RED, deny, "chat.deny_hint"));
	}

	private static Component renderInvite(SharedCoordinatesProtocol.Message message, LocalPlayer self,
			String selfName) {
		if (!message.other().equalsIgnoreCase(selfName)) {
			return null;
		}
		String coordsText = SharedCoordinatesProtocol.formatCoordinates(message.x(), message.y(), message.z());
		String accept = "/tweakify_ctp invite_accept " + message.name() + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.x()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.y()) + " "
			+ SharedCoordinatesProtocol.formatCoordinate(message.z()) + " " + message.dimension();
		String deny = "/tweakify_ctp invite_deny " + message.name();
		MutableComponent inviteText = Component.translatable(CHAT_PREFIX + "chat.invite",
			message.name(), coordsText).withStyle(ChatFormatting.GOLD);
		if (!isTrustedAdmin(self, message.name())) {
			inviteText.append(Component.literal(" "))
				.append(Component.translatable(CHAT_PREFIX + "chat.invite_unverified")
					.withStyle(ChatFormatting.DARK_GRAY));
		}
		return Component.literal("")
			.append(inviteText)
			.append(Component.literal(" "))
			.append(button("chat.accept", ChatFormatting.GREEN, accept, "chat.invite_accept_hint"))
			.append(Component.literal(" "))
			.append(button("chat.deny", ChatFormatting.RED, deny, "chat.invite_deny_hint"));
	}

	// 管理员收到接受回执后不会自动执行 /tp，必须点击确认。
	private static Component renderInviteAcceptPrompt(String target) {
		String confirm = "/tweakify_ctp invite_confirm " + target;
		String ignore = "/tweakify_ctp invite_ignore " + target;
		return Component.literal("")
			.append(Component.translatable(CHAT_PREFIX + "chat.invite_accepted_to_admin", target)
				.withStyle(ChatFormatting.GOLD))
			.append(Component.literal(" "))
			.append(button("chat.confirm", ChatFormatting.GREEN, confirm, "chat.confirm_hint"))
			.append(Component.literal(" "))
			.append(button("chat.ignore", ChatFormatting.RED, ignore, "chat.ignore_hint"));
	}

	private static MutableComponent button(String labelKey, ChatFormatting color, String command,
			String hoverKey) {
		return Component.translatable(CHAT_PREFIX + labelKey).withStyle(style -> style
			.withColor(color)
			.withUnderlined(true)
			.withClickEvent(new ClickEvent.RunCommand(command))
			.withHoverEvent(new HoverEvent.ShowText(Component.translatable(CHAT_PREFIX + hoverKey))));
	}

	private static Component dimensionName(String dimension) {
		return switch (dimension) {
			case "minecraft:overworld" -> Component.translatable(CHAT_PREFIX + "dimension.overworld");
			case "minecraft:the_nether" -> Component.translatable(CHAT_PREFIX + "dimension.nether");
			case "minecraft:the_end" -> Component.translatable(CHAT_PREFIX + "dimension.end");
			default -> Component.literal(dimension);
		};
	}
}
