package com.gtzc.tweakify.config;

import java.util.List;
import java.util.Objects;

/**
 * 一个自定义实体高亮预设：示例数据由 {@link HighlightPresetCodec} 编解码后存进配置列表。
 *
 * <p>优先级等于列表顺序：靠前的预设先匹配，命中即停止。名称允许为空，界面显示时
 * 回退为“预设 N”；选择器语义与 {@link EntityHighlightMatcher} 一致。
 */
public record HighlightPreset(String name, boolean enabled, String style, String color, List<String> entities) {
	public HighlightPreset {
		name = name == null ? "" : name;
		style = style == null || style.isBlank()
			? TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT : style;
		color = color == null || color.isBlank()
			? TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT : color;
		entities = entities == null ? List.of() : entities.stream().filter(Objects::nonNull).toList();
	}

	public HighlightPreset withName(String value) {
		return new HighlightPreset(value, this.enabled, this.style, this.color, this.entities);
	}

	public HighlightPreset withEnabled(boolean value) {
		return new HighlightPreset(this.name, value, this.style, this.color, this.entities);
	}

	public HighlightPreset withStyle(String value) {
		return new HighlightPreset(this.name, this.enabled, value, this.color, this.entities);
	}

	public HighlightPreset withColor(String value) {
		return new HighlightPreset(this.name, this.enabled, this.style, value, this.entities);
	}

	public HighlightPreset withEntities(List<String> value) {
		return new HighlightPreset(this.name, this.enabled, this.style, this.color, value);
	}
}
