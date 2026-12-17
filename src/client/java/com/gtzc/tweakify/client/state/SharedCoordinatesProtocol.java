package com.gtzc.tweakify.client.state;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 共享坐标的聊天消息协议（纯逻辑，便于单测）。
 *
 * <p>纯客户端模组没有服务端通道，协议内容直接作为普通聊天消息发送，
 * 其他安装了模组的客户端从消息文本中解析 {@code [CTP] ... [/CTP]} 协议段并渲染成可点击界面；
 * 协议段可以前后携带普通文字（例如“我在{ctp}”），解析时只替换协议段、保留其余文字。
 * 未安装模组的客户端只会看到原始文本。所有字段在编解码时都做格式校验，
 * 避免把聊天内容拼进指令时发生指令注入。
 */
public final class SharedCoordinatesProtocol {
	public static final String MARKER = "[CTP]";
	public static final String END_MARKER = "[/CTP]";
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.-]{1,32}");
	private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final double MAX_COORDINATE = 30_000_000.0;

	public enum Kind {
		SHARE,
		REQUEST,
		ACCEPT,
		DENY,
		INVITE,
		INVITE_ACCEPT,
		INVITE_DENY
	}

	/** 聊天原文中一个合法的协议段，区间为 [start, end)。 */
	public record Token(int start, int end, Message message) {
	}

	/**
	 * 一条协议消息。所有种类的 name 都表示实际发送者；管理员身份不再写在协议里，
	 * 由接收端根据真实发送者与本地可信管理员名单 / 集成服务端权限校验判断。
	 * SHARE：name=分享者、带坐标；
	 * REQUEST：name=请求者、other=管理员、带坐标；
	 * ACCEPT/DENY：name=管理员、other=请求者；
	 * INVITE：name=管理员、other=被邀请者、带坐标；
	 * INVITE_ACCEPT：name=被邀请者、other=管理员、带坐标；
	 * INVITE_DENY：name=被邀请者、other=管理员。
	 */
	public record Message(Kind kind, String name, String other,
			double x, double y, double z, String dimension) {
	}

	private SharedCoordinatesProtocol() {
	}

	public static String encodeShare(String name, double x, double y, double z, String dimension) {
		return wrap("share " + name + " "
			+ formatCoordinate(x) + " " + formatCoordinate(y) + " " + formatCoordinate(z) + " " + dimension);
	}

	public static String encodeRequest(String requester, String admin, double x, double y, double z,
			String dimension) {
		return wrap("request " + requester + " " + admin + " "
			+ formatCoordinate(x) + " " + formatCoordinate(y) + " " + formatCoordinate(z) + " " + dimension);
	}

	public static String encodeAccept(String admin, String requester) {
		return wrap("accept " + admin + " " + requester);
	}

	public static String encodeDeny(String admin, String requester) {
		return wrap("deny " + admin + " " + requester);
	}

	public static String encodeInvite(String admin, String target, double x, double y, double z,
			String dimension) {
		return wrap("invite " + admin + " " + target + " "
			+ formatCoordinate(x) + " " + formatCoordinate(y) + " " + formatCoordinate(z) + " " + dimension);
	}

	public static String encodeInviteAccept(String target, String admin, double x, double y, double z,
			String dimension) {
		return wrap("invite_accept " + target + " " + admin + " "
			+ formatCoordinate(x) + " " + formatCoordinate(y) + " " + formatCoordinate(z) + " " + dimension);
	}

	public static String encodeInviteDeny(String target, String admin) {
		return wrap("invite_deny " + target + " " + admin);
	}

	private static String wrap(String body) {
		return MARKER + " " + body + " " + END_MARKER;
	}

	// 扫描聊天原文中的全部协议段；未带结束标记或在协议外引用 [CTP] 的普通文字不会命中。
	public static List<Token> findTokens(String text) {
		if (text == null || text.isEmpty()) {
			return List.of();
		}
		List<Token> tokens = new ArrayList<>();
		int search = 0;
		while (search < text.length()) {
			int start = text.indexOf(MARKER, search);
			if (start < 0) {
				break;
			}
			int bodyStart = start + MARKER.length();
			int endStart = text.indexOf(END_MARKER, bodyStart);
			if (endStart < 0) {
				break;
			}
			Optional<Message> parsed = parseBody(text.substring(bodyStart, endStart));
			if (parsed.isPresent()) {
				int tokenEnd = endStart + END_MARKER.length();
				tokens.add(new Token(start, tokenEnd, parsed.get()));
				search = tokenEnd;
			} else {
				search = bodyStart;
			}
		}
		return List.copyOf(tokens);
	}

	// 解析单条完整协议消息（兼容旧版没有结束标记的整条消息）；带普通前后缀时返回空。
	public static Optional<Message> parse(String text) {
		if (text == null || text.isEmpty()) {
			return Optional.empty();
		}
		List<Token> tokens = findTokens(text);
		if (!tokens.isEmpty()) {
			Token first = tokens.get(0);
			if (tokens.size() == 1
				&& text.substring(0, first.start()).isBlank()
				&& text.substring(first.end()).isBlank()) {
				return Optional.of(first.message());
			}
			return Optional.empty();
		}
		String trimmed = text.trim();
		if (!trimmed.startsWith(MARKER) || trimmed.contains(END_MARKER)) {
			return Optional.empty();
		}
		return parseBody(trimmed.substring(MARKER.length()));
	}

	private static Optional<Message> parseBody(String body) {
		if (body == null) {
			return Optional.empty();
		}
		String trimmed = body.trim();
		if (trimmed.isEmpty()) {
			return Optional.empty();
		}
		String[] tokens = trimmed.split("\\s+");
		try {
			return switch (tokens[0]) {
				case "share" -> {
					if (tokens.length != 6) {
						yield Optional.empty();
					}
					String name = checkedName(tokens[1]);
					Coordinates coords = checkedCoordinates(tokens[2], tokens[3], tokens[4], tokens[5]);
					yield Optional.of(new Message(Kind.SHARE, name, "",
						coords.x, coords.y, coords.z, coords.dimension));
				}
				case "request" -> {
					if (tokens.length != 7) {
						yield Optional.empty();
					}
					String requester = checkedName(tokens[1]);
					String admin = checkedName(tokens[2]);
					Coordinates coords = checkedCoordinates(tokens[3], tokens[4], tokens[5], tokens[6]);
					yield Optional.of(new Message(Kind.REQUEST, requester, admin,
						coords.x, coords.y, coords.z, coords.dimension));
				}
				case "accept" -> {
					if (tokens.length != 3) {
						yield Optional.empty();
					}
					yield Optional.of(new Message(Kind.ACCEPT, checkedName(tokens[1]),
						checkedName(tokens[2]), 0, 0, 0, ""));
				}
				case "deny" -> {
					if (tokens.length != 3) {
						yield Optional.empty();
					}
					yield Optional.of(new Message(Kind.DENY, checkedName(tokens[1]),
						checkedName(tokens[2]), 0, 0, 0, ""));
				}
				case "invite" -> {
					if (tokens.length != 7) {
						yield Optional.empty();
					}
					String admin = checkedName(tokens[1]);
					String target = checkedName(tokens[2]);
					Coordinates coords = checkedCoordinates(tokens[3], tokens[4], tokens[5], tokens[6]);
					yield Optional.of(new Message(Kind.INVITE, admin, target,
						coords.x, coords.y, coords.z, coords.dimension));
				}
				case "invite_accept" -> {
					if (tokens.length != 7) {
						yield Optional.empty();
					}
					String target = checkedName(tokens[1]);
					String admin = checkedName(tokens[2]);
					Coordinates coords = checkedCoordinates(tokens[3], tokens[4], tokens[5], tokens[6]);
					yield Optional.of(new Message(Kind.INVITE_ACCEPT, target, admin,
						coords.x, coords.y, coords.z, coords.dimension));
				}
				case "invite_deny" -> {
					if (tokens.length != 3) {
						yield Optional.empty();
					}
					yield Optional.of(new Message(Kind.INVITE_DENY, checkedName(tokens[1]),
						checkedName(tokens[2]), 0, 0, 0, ""));
				}
				default -> Optional.empty();
			};
		} catch (IllegalArgumentException exception) {
			return Optional.empty();
		}
	}

	private record Coordinates(double x, double y, double z, String dimension) {
	}

	private static Coordinates checkedCoordinates(String x, String y, String z, String dimension) {
		return new Coordinates(parseCoordinate(x), parseCoordinate(y), parseCoordinate(z),
			checkedDimension(dimension));
	}

	public static boolean isValidName(String name) {
		return name != null && NAME.matcher(name).matches();
	}

	public static boolean isValidDimension(String dimension) {
		return dimension != null && DIMENSION.matcher(dimension).matches();
	}

	public static String checkedName(String name) {
		if (!isValidName(name)) {
			throw new IllegalArgumentException("invalid player name");
		}
		return name;
	}

	public static String checkedDimension(String dimension) {
		switch (dimension) {
			case "overworld" -> dimension = "minecraft:overworld";
			case "the_nether" -> dimension = "minecraft:the_nether";
			case "the_end" -> dimension = "minecraft:the_end";
			default -> {
			}
		}
		if (!isValidDimension(dimension)) {
			throw new IllegalArgumentException("invalid dimension");
		}
		return dimension;
	}

	public static double parseCoordinate(String value) {
		if (value == null || value.isEmpty()) {
			throw new IllegalArgumentException("invalid coordinate");
		}
		double parsed;
		try {
			parsed = Double.parseDouble(value);
		} catch (NumberFormatException exception) {
			throw new IllegalArgumentException("invalid coordinate", exception);
		}
		if (!Double.isFinite(parsed) || Math.abs(parsed) > MAX_COORDINATE) {
			throw new IllegalArgumentException("coordinate out of range");
		}
		return parsed;
	}

	// 坐标统一保留最多两位小数并去掉多余的 0，显示与命令拼接共用同一份格式。
	public static String formatCoordinate(double value) {
		if (!Double.isFinite(value) || Math.abs(value) > MAX_COORDINATE) {
			throw new IllegalArgumentException("coordinate out of range");
		}
		BigDecimal rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
		if (rounded.signum() == 0) {
			return "0";
		}
		return rounded.toPlainString();
	}

	// 供界面直接显示的坐标串："(x, y, z)"。
	public static String formatCoordinates(double x, double y, double z) {
		return "(" + formatCoordinate(x) + ", " + formatCoordinate(y) + ", " + formatCoordinate(z) + ")";
	}

	// 指令参数中的维度可能省略命名空间，补成完整 ID；非法值抛异常由调用方兜底。
	public static String normalizeDimensionArgument(String value) {
		if (value == null) {
			throw new IllegalArgumentException("invalid dimension");
		}
		String normalized = value.toLowerCase(Locale.ROOT);
		if (!normalized.contains(":")) {
			normalized = "minecraft:" + normalized;
		}
		return checkedDimension(normalized);
	}
}
