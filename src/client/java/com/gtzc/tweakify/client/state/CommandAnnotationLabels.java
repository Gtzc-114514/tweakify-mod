package com.gtzc.tweakify.client.state;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.resources.language.I18n;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 指令注释的中英双语对照：所有词条文本都来自语言文件的
 * {@code tweakify-mod.command_annotation.*} 键，支持自定义词条覆盖（自定义优先于内置）。
 *
 * <p>查找顺序：自定义词条 → 精确路径词条 → 参数候选（选择器/枚举/资源 ID）→
 * 通用 token 词条。内置词条改编自参考模组「指令汉语对照」（MIT，Copyright (c) 2026 Meng-Xi-Ya），
 * 已适配 Minecraft 26.3。
 */
public final class CommandAnnotationLabels {
	static final String KEY_PREFIX = "tweakify-mod.command_annotation.";
	static final String PATH_PREFIX = KEY_PREFIX + "path.";
	static final String TOKEN_PREFIX = KEY_PREFIX + "token.";
	static final String GAMERULE_PREFIX = KEY_PREFIX + "gamerule.";
	static final String ARGUMENT_PREFIX = KEY_PREFIX + "argument.";
	static final String USAGE_PREFIX = KEY_PREFIX + "usage.";

	private static List<String> cachedCustomSource;
	private static Map<String, String> cachedCustom = Map.of();

	private CommandAnnotationLabels() {
	}

	// 运行时语言查询：缺失键返回 key 本身，这里折算成 null 以便逐级回退。
	static String localize(String key) {
		String value = I18n.get(key);
		if (value == null || value.isEmpty() || value.equals(key)) {
			return null;
		}
		return value;
	}

	static String lookup(java.util.function.Function<String, String> localizer, String key) {
		if (localizer == null || key == null) {
			return null;
		}
		String value = localizer.apply(key);
		return value == null || value.isEmpty() ? null : value;
	}

	// 自定义词条缓存：配置列表整体替换引用，引用未变时复用解析结果。
	public static Map<String, String> customLabels(List<String> source) {
		if (source == cachedCustomSource) {
			return cachedCustom;
		}
		Map<String, String> parsed = parseCustomLabels(source);
		cachedCustomSource = source;
		cachedCustom = parsed;
		return parsed;
	}

	// 解析自定义词条列表：每行 "指令路径<TAB>中文"；忽略空行与无分隔符的行。
	static Map<String, String> parseCustomLabels(List<String> lines) {
		if (lines == null || lines.isEmpty()) {
			return Map.of();
		}
		Map<String, String> result = new LinkedHashMap<>();
		for (String line : lines) {
			if (line == null) {
				continue;
			}
			int tab = line.indexOf('\t');
			if (tab < 0) {
				tab = line.indexOf('|');
			}
			if (tab <= 0 || tab + 1 >= line.length()) {
				continue;
			}
			String path = normalizePath(line.substring(0, tab));
			String label = line.substring(tab + 1).strip();
			if (path.isEmpty() || label.isEmpty() || label.length() > 160) {
				continue;
			}
			result.put(path, label);
		}
		return Map.copyOf(result);
	}

	public static String display(String original, int start, String input, String order,
			Map<String, String> customLabels) {
		return format(original, translation(original, start, input, customLabels), order);
	}

	public static String translation(String original, int start, String input, Map<String, String> customLabels) {
		return translation(original, start, input, customLabels, CommandAnnotationLabels::localize);
	}

	public static String translation(String original, int start, String input, Map<String, String> customLabels,
			java.util.function.Function<String, String> localizer) {
		if (!input.startsWith("/") || start < 1 || start > input.length()) {
			return null;
		}
		String customLabel = lookupCustom(customLabels, original, start, input);
		if (customLabel != null) {
			return customLabel;
		}
		String key = original.toLowerCase(Locale.ROOT);
		if (start == 1) {
			String root = commandKey(key);
			return lookup(localizer, PATH_PREFIX + "@/" + root);
		}
		String prefix = input.substring(1, start);
		boolean wordBoundary = !prefix.isEmpty()
			&& Character.isWhitespace(prefix.charAt(prefix.length() - 1));
		if (wordBoundary) {
			String pathLabel = subcommandLabel(key, prefix, localizer);
			if (pathLabel != null) {
				return pathLabel;
			}
		}
		String argumentLabel = CommandAnnotationArgumentLabels.translate(original, input, start, localizer);
		if (argumentLabel != null) {
			return argumentLabel;
		}
		return wordBoundary ? lookup(localizer, TOKEN_PREFIX + key) : null;
	}

	// 按排列选项拼出紧凑显示串；计算弹窗宽度与纯文本预览共用。
	public static String format(String original, String label, String order) {
		if (label == null) {
			return original;
		}
		return switch (order) {
			case TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST -> label + ":" + original;
			case TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY -> label;
			case TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY -> original;
			default -> original + ":" + label;
		};
	}

	private static String lookupCustom(Map<String, String> customLabels, String original, int start, String input) {
		if (customLabels == null || customLabels.isEmpty() || original.isEmpty()) {
			return null;
		}
		if (start > 1 && !Character.isWhitespace(input.charAt(start - 1))) {
			return null;
		}
		String candidate = input.substring(0, start) + original;
		if (candidate.length() > 257) {
			return null;
		}
		return customLabels.get(normalizePath(candidate));
	}

	static String normalizePath(String path) {
		String normalized = path.strip();
		if (normalized.startsWith("/")) {
			normalized = normalized.substring(1);
		}
		normalized = normalized.replaceAll(" +", " ").toLowerCase(Locale.ROOT);
		if (normalized.startsWith("minecraft:")) {
			normalized = normalized.substring("minecraft:".length());
		}
		return normalized;
	}

	private static String subcommandLabel(String key, String prefix,
			java.util.function.Function<String, String> localizer) {
		if (prefix.isEmpty() || !Character.isWhitespace(prefix.charAt(prefix.length() - 1))) {
			return null;
		}
		String[] words = prefix.strip().toLowerCase(Locale.ROOT).split("\\s+");
		words[0] = commandKey(words[0]);
		words[0] = switch (words[0]) {
			case "/schematic", "schem", "schematic" -> "schem";
			case "sparkc" -> "spark";
			case "we" -> "worldedit";
			default -> words[0];
		};
		if (words.length > 1 && (words[0].equals("player") || words[0].equals("playeraction"))) {
			words[1] = "*";
		}
		String path = String.join("/", words);
		String label = lookup(localizer, PATH_PREFIX + path + "/" + key);
		if (label != null) {
			return label;
		}
		if (path.equals("carpet") || path.equals("carpet/setdefault") || path.equals("carpet/removedefault")) {
			return CarpetRules.NAMES.get(key);
		}
		if (words.length == 2 && words[0].equals("track")) {
			label = lookup(localizer, PATH_PREFIX + "track/entity/" + key);
			if (label != null) {
				return label;
			}
		}
		if (words.length == 8 && words[0].equals("fill")) {
			label = lookup(localizer, PATH_PREFIX + "fill/mode/" + key);
			if (label != null) {
				return label;
			}
		}
		if (words.length >= 7 && words[0].equals("player") && words[2].equals("spawn")
			&& words[3].equals("at")) {
			if (words.length == 7) {
				return lookup(localizer, PATH_PREFIX + "player/*/spawn/at/position/" + key);
			}
			if (words.length == 10 && words[7].equals("facing")) {
				return lookup(localizer, PATH_PREFIX + "player/*/spawn/at/position/facing/rotation/" + key);
			}
		}
		return null;
	}

	private static String commandKey(String key) {
		return key.startsWith("minecraft:") ? key.substring("minecraft:".length()) : key;
	}

	private static Reader open(String resource) {
		InputStream stream = CommandAnnotationLabels.class.getResourceAsStream(resource);
		return stream == null ? null : new InputStreamReader(stream, StandardCharsets.UTF_8);
	}

	// Carpet 系列模组的规则名中文取自其自身语言文件；未安装时返回空表。
	private static final class CarpetRules {
		private static final Pattern AMS_RULE = Pattern.compile("^ {6}([A-Za-z][A-Za-z0-9_]*): *$");
		private static final Map<String, String> NAMES = load();

		private static Map<String, String> load() {
			Map<String, String> labels = new HashMap<>();
			loadJson(labels, "/assets/carpet/lang/zh_cn.json", "carpet.rule.");
			loadJson(labels, "/assets/carpettisaddition/lang/zh_cn.json",
				"carpettisaddition.carpet_translations.rule.");
			loadAms(labels);
			return Map.copyOf(labels);
		}

		private static void loadJson(Map<String, String> labels, String resource, String prefix) {
			try (Reader reader = open(resource)) {
				if (reader == null) {
					return;
				}
				for (Map.Entry<String, JsonElement> entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
					String key = entry.getKey();
					JsonElement value = entry.getValue();
					if (!key.startsWith(prefix) || !key.endsWith(".name") || !value.isJsonPrimitive()) {
						continue;
					}
					String rule = key.substring(prefix.length(), key.length() - ".name".length());
					add(labels, rule, value.getAsString());
				}
			} catch (IOException | RuntimeException exception) {
				System.getLogger("tweakify-mod").log(System.Logger.Level.WARNING,
					"Could not read " + resource, exception);
			}
		}

		private static void loadAms(Map<String, String> labels) {
			String resource = "/assets/carpetamsaddition/lang/zh_cn.yml";
			try (Reader reader = open(resource)) {
				if (reader == null) {
					return;
				}
				BufferedReader lines = new BufferedReader(reader);
				boolean translations = false;
				boolean rules = false;
				String rule = null;
				for (String line; (line = lines.readLine()) != null;) {
					if (line.isBlank() || line.stripLeading().startsWith("#")) {
						continue;
					}
					if (!line.startsWith("   ")) {
						translations = line.stripTrailing().equals("  carpet_translations:");
						rules = false;
					} else if (translations && !line.startsWith("     ")) {
						rules = line.stripTrailing().equals("    rule:");
						rule = null;
					} else if (rules && !line.startsWith("       ")) {
						Matcher match = AMS_RULE.matcher(line);
						rule = match.matches() ? match.group(1) : null;
					} else if (rules && rule != null && line.startsWith("        name: ")) {
						String name = line.substring("        name: ".length()).strip();
						if (name.startsWith("'") && name.endsWith("'") && name.length() > 1) {
							name = name.substring(1, name.length() - 1).replace("''", "'");
						} else if (name.startsWith("\"") && name.endsWith("\"") && name.length() > 1) {
							name = name.substring(1, name.length() - 1);
						}
						add(labels, rule, name);
					}
				}
			} catch (IOException exception) {
				System.getLogger("tweakify-mod").log(System.Logger.Level.WARNING,
					"Could not read " + resource, exception);
			}
		}

		private static void add(Map<String, String> labels, String rule, String label) {
			if (!rule.isEmpty() && rule.indexOf('.') < 0 && !label.isBlank()) {
				labels.putIfAbsent(rule.toLowerCase(Locale.ROOT), label);
			}
		}
	}
}
