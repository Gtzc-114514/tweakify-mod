package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 指令注释的候选行数：10 / 15 / 20 行或自动（按屏幕高度截断）。
 */
public enum CommandAnnotationRows implements CodeOptionEntry {
	TEN(TweakifyModConfig.COMMAND_ANNOTATION_ROWS_TEN,
		"tweakify-mod.config.general.option.commandAnnotationRows.ten"),
	FIFTEEN(TweakifyModConfig.COMMAND_ANNOTATION_ROWS_FIFTEEN,
		"tweakify-mod.config.general.option.commandAnnotationRows.fifteen"),
	TWENTY(TweakifyModConfig.COMMAND_ANNOTATION_ROWS_TWENTY,
		"tweakify-mod.config.general.option.commandAnnotationRows.twenty"),
	AUTO(TweakifyModConfig.COMMAND_ANNOTATION_ROWS_AUTO,
		"tweakify-mod.config.general.option.commandAnnotationRows.auto");

	private final String code;
	private final String translationKey;

	CommandAnnotationRows(String code, String translationKey) {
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

	public static CommandAnnotationRows fromCode(String code) {
		for (CommandAnnotationRows rows : values()) {
			if (rows.code.equals(code)) {
				return rows;
			}
		}
		return TEN;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
