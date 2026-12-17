package com.gtzc.tweakify.client.state;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 指令注释的中文参数提示：翻译 Brigadier smart usage 里的占位参数名。
 * 参数名文本来自语言文件的 {@code tweakify-mod.command_annotation.usage.*} 键；
 * 参数集合与参考模组「指令汉语对照」一致（MIT，Copyright (c) 2026 Meng-Xi-Ya）。
 */
public final class CommandAnnotationUsageLabels {
	private static final Pattern PARAMETER = Pattern.compile("<([A-Za-z0-9_]+)>");

	private CommandAnnotationUsageLabels() {
	}

	public static String translate(String usage) {
		return translate(usage, CommandAnnotationLabels::localize);
	}

	static String translate(String usage, Function<String, String> localizer) {
		if (usage == null || usage.isEmpty()) {
			return usage;
		}
		Matcher matcher = PARAMETER.matcher(usage);
		return matcher.replaceAll(match -> {
			String name = match.group(1);
			String label = CommandAnnotationLabels.lookup(localizer,
				CommandAnnotationLabels.USAGE_PREFIX + name.toLowerCase(Locale.ROOT));
			return "<" + (label == null ? name : label) + ">";
		});
	}
}
