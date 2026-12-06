package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 单个高亮预设的描边样式：inherit 跟随全局，其余覆盖全局样式。
 * 显示名复用全局样式的语言键，只有「跟随全局」需要单独翻译。
 */
public enum EntityHighlightPresetStyle implements CodeOptionEntry {
	INHERIT(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT,
		"tweakify-mod.config.highlight.option.entityHighlightPreset.inherit", null),
	OUTLINE(TweakifyModConfig.ENTITY_HIGHLIGHT_STYLE_OUTLINE,
		"tweakify-mod.config.highlight.option.entityHighlightStyle.outline", EntityHighlightStyle.OUTLINE),
	BLINK(TweakifyModConfig.ENTITY_HIGHLIGHT_STYLE_BLINK,
		"tweakify-mod.config.highlight.option.entityHighlightStyle.blink", EntityHighlightStyle.BLINK),
	RAINBOW(TweakifyModConfig.ENTITY_HIGHLIGHT_STYLE_RAINBOW,
		"tweakify-mod.config.highlight.option.entityHighlightStyle.rainbow", EntityHighlightStyle.RAINBOW),
	PULSE(TweakifyModConfig.ENTITY_HIGHLIGHT_STYLE_PULSE,
		"tweakify-mod.config.highlight.option.entityHighlightStyle.pulse", EntityHighlightStyle.PULSE);

	private final String code;
	private final String translationKey;
	private final EntityHighlightStyle style;

	EntityHighlightPresetStyle(String code, String translationKey, EntityHighlightStyle style) {
		this.code = code;
		this.translationKey = translationKey;
		this.style = style;
	}

	@Override
	public String code() {
		return this.code;
	}

	@Override
	public String translationKey() {
		return this.translationKey;
	}

	// 预设样式 → 实际生效样式；inherit 或未知取值都回落到全局样式。
	public static EntityHighlightStyle resolve(String presetCode, String globalCode) {
		EntityHighlightPresetStyle preset = fromCode(presetCode);
		return preset.style == null ? EntityHighlightStyle.fromCode(globalCode) : preset.style;
	}

	public static EntityHighlightPresetStyle fromCode(String code) {
		for (EntityHighlightPresetStyle style : values()) {
			if (style.code.equals(code)) {
				return style;
			}
		}
		return INHERIT;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
