package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 单个高亮预设的描边颜色：inherit 跟随全局，其余覆盖全局颜色。
 * palette 的颜色值沿用全局调色板，避免两套颜色表漂移。
 */
public enum EntityHighlightPresetColor implements CodeOptionEntry {
	INHERIT(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT,
		"tweakify-mod.config.highlight.option.entityHighlightPreset.inherit", true, 0),
	VANILLA(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_VANILLA,
		"tweakify-mod.config.highlight.option.entityHighlightColor.vanilla", false, 0),
	WHITE(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_WHITE,
		"tweakify-mod.config.highlight.option.entityHighlightColor.white", false, 0xFFFFFF),
	RED(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_RED,
		"tweakify-mod.config.highlight.option.entityHighlightColor.red", false, 0xFF5555),
	GREEN(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_GREEN,
		"tweakify-mod.config.highlight.option.entityHighlightColor.green", false, 0x55FF55),
	BLUE(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_BLUE,
		"tweakify-mod.config.highlight.option.entityHighlightColor.blue", false, 0x5555FF),
	YELLOW(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_YELLOW,
		"tweakify-mod.config.highlight.option.entityHighlightColor.yellow", false, 0xFFFF55),
	CYAN(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_CYAN,
		"tweakify-mod.config.highlight.option.entityHighlightColor.cyan", false, 0x55FFFF),
	MAGENTA(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_MAGENTA,
		"tweakify-mod.config.highlight.option.entityHighlightColor.magenta", false, 0xFF55FF);

	private final String code;
	private final String translationKey;
	private final boolean inherit;
	private final int rgb;

	EntityHighlightPresetColor(String code, String translationKey, boolean inherit, int rgb) {
		this.code = code;
		this.translationKey = translationKey;
		this.inherit = inherit;
		this.rgb = rgb;
	}

	@Override
	public String code() {
		return this.code;
	}

	@Override
	public String translationKey() {
		return this.translationKey;
	}

	// 预设颜色 → 实际 ARGB；0 表示沿用原版队伍色（vanilla）或跟随全局后仍是 vanilla。
	public static int argb(String presetCode, String globalCode) {
		EntityHighlightPresetColor preset = fromCode(presetCode);
		if (preset.inherit) {
			return EntityHighlightColor.argbOf(globalCode);
		}
		return preset.rgb == 0 ? 0 : 0xFF000000 | preset.rgb;
	}

	public static EntityHighlightPresetColor fromCode(String code) {
		for (EntityHighlightPresetColor color : values()) {
			if (color.code.equals(code)) {
				return color;
			}
		}
		return INHERIT;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
