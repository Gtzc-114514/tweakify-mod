package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 指令注释的候选排列顺序：英文在前 / 中文在前 / 只显示中文 / 只显示英文。
 * 与参考模组「指令汉语对照」的排列选项一致。
 */
public enum CommandAnnotationOrder implements CodeOptionEntry {
	ENGLISH_FIRST(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST,
		"tweakify-mod.config.general.option.commandAnnotationOrder.english_first"),
	CHINESE_FIRST(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST,
		"tweakify-mod.config.general.option.commandAnnotationOrder.chinese_first"),
	CHINESE_ONLY(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY,
		"tweakify-mod.config.general.option.commandAnnotationOrder.chinese_only"),
	ENGLISH_ONLY(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY,
		"tweakify-mod.config.general.option.commandAnnotationOrder.english_only");

	private final String code;
	private final String translationKey;

	CommandAnnotationOrder(String code, String translationKey) {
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

	public static CommandAnnotationOrder fromCode(String code) {
		for (CommandAnnotationOrder order : values()) {
			if (order.code.equals(code)) {
				return order;
			}
		}
		return ENGLISH_FIRST;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
