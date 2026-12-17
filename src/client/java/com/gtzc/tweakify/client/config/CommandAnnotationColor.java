package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 指令注释的配色：与参考模组「指令汉语对照」同一组颜色与 ARGB 值。
 */
public enum CommandAnnotationColor implements CodeOptionEntry {
	WHITE(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_WHITE,
		"tweakify-mod.config.general.option.commandAnnotationColor.white", 0xFFFFFFFF),
	GRAY(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_GRAY,
		"tweakify-mod.config.general.option.commandAnnotationColor.gray", 0xFFAAAAAA),
	AQUA(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_AQUA,
		"tweakify-mod.config.general.option.commandAnnotationColor.aqua", 0xFF55FFFF),
	BLUE(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_BLUE,
		"tweakify-mod.config.general.option.commandAnnotationColor.blue", 0xFF77AAFF),
	GREEN(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_GREEN,
		"tweakify-mod.config.general.option.commandAnnotationColor.green", 0xFF55FF55),
	YELLOW(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_YELLOW,
		"tweakify-mod.config.general.option.commandAnnotationColor.yellow", 0xFFFFFF55),
	GOLD(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_GOLD,
		"tweakify-mod.config.general.option.commandAnnotationColor.gold", 0xFFFFAA00),
	PINK(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_PINK,
		"tweakify-mod.config.general.option.commandAnnotationColor.pink", 0xFFFF55FF),
	RED(TweakifyModConfig.COMMAND_ANNOTATION_COLOR_RED,
		"tweakify-mod.config.general.option.commandAnnotationColor.red", 0xFFFF5555);

	private final String code;
	private final String translationKey;
	private final int argb;

	CommandAnnotationColor(String code, String translationKey, int argb) {
		this.code = code;
		this.translationKey = translationKey;
		this.argb = argb;
	}

	@Override
	public String code() {
		return this.code;
	}

	@Override
	public String translationKey() {
		return this.translationKey;
	}

	public int argb() {
		return this.argb;
	}

	public static CommandAnnotationColor fromCode(String code) {
		for (CommandAnnotationColor color : values()) {
			if (color.code.equals(code)) {
				return color;
			}
		}
		return AQUA;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
