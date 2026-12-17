package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 指令注释的候选布局：紧凑（冒号分隔）或双列（按字体宽度分别左对齐，不加冒号）。
 */
public enum CommandAnnotationLayout implements CodeOptionEntry {
	COMPACT(TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COMPACT,
		"tweakify-mod.config.general.option.commandAnnotationLayout.compact"),
	COLUMNS(TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS,
		"tweakify-mod.config.general.option.commandAnnotationLayout.columns");

	private final String code;
	private final String translationKey;

	CommandAnnotationLayout(String code, String translationKey) {
		this.code = code;
		this.translationKey = translationKey;
	}

	@Override
	public String code() {
		return this.code;
	}

	@Override
	public String translationKey() {
		return this.translationKey;
	}

	public static CommandAnnotationLayout fromCode(String code) {
		for (CommandAnnotationLayout layout : values()) {
			if (layout.code.equals(code)) {
				return layout;
			}
		}
		return COMPACT;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
