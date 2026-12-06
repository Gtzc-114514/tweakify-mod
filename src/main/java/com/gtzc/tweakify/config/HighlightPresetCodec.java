package com.gtzc.tweakify.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 高亮预设的配置列表编解码。
 *
 * <p>配置里每行格式固定为 {@code 名称|启用|样式|颜色|选择器1,选择器2}：
 * 名称不能包含分隔符 {@code |}，选择器不能包含逗号（实体 ID / 标签 / 通配符均满足）。
 * 界面只通过编辑器修改这份数据，配置页不直接展示原始行。
 *
 * <p>行数限制在 {@link #MAX_PRESETS} 以内，避免手工改坏配置后每帧扫描过长的列表。
 */
public final class HighlightPresetCodec {
	public static final int MAX_PRESETS = 64;
	public static final int MAX_NAME_LENGTH = 48;

	private static final String FIELD_SEPARATOR = "|";
	private static final String ENTITY_SEPARATOR = ",";
	private static final String ENABLED = "1";
	private static final String DISABLED = "0";
	private static final int FIELD_COUNT = 5;

	private HighlightPresetCodec() {
	}

	public static String encode(HighlightPreset preset) {
		HighlightPreset sanitized = sanitize(preset);
		return String.join(FIELD_SEPARATOR,
			sanitized.name(),
			sanitized.enabled() ? ENABLED : DISABLED,
			sanitized.style(),
			sanitized.color(),
			String.join(ENTITY_SEPARATOR, sanitized.entities()));
	}

	public static List<String> encodeAll(List<HighlightPreset> presets) {
		if (presets == null || presets.isEmpty()) {
			return new ArrayList<>();
		}
		List<String> rows = new ArrayList<>();
		for (HighlightPreset preset : presets) {
			if (rows.size() >= MAX_PRESETS) {
				break;
			}
			if (preset != null) {
				rows.add(encode(preset));
			}
		}
		return rows;
	}

	// 单行解码：格式不完整的行直接丢弃；样式/颜色/选择器统一收敛到合法值。
	public static HighlightPreset decode(String row) {
		if (row == null || row.isBlank()) {
			return null;
		}
		String[] fields = row.split("\\" + FIELD_SEPARATOR, FIELD_COUNT);
		if (fields.length < FIELD_COUNT) {
			return null;
		}
		boolean enabled = ENABLED.equals(fields[1].trim())
			|| "true".equalsIgnoreCase(fields[1].trim());
		return sanitize(new HighlightPreset(
			fields[0],
			enabled,
			fields[2],
			fields[3],
			splitEntities(fields[4])));
	}

	public static List<HighlightPreset> decodeAll(List<String> rows) {
		List<HighlightPreset> presets = new ArrayList<>();
		if (rows == null) {
			return presets;
		}
		for (String row : rows) {
			if (presets.size() >= MAX_PRESETS) {
				break;
			}
			HighlightPreset preset = decode(row);
			if (preset != null) {
				presets.add(preset);
			}
		}
		return presets;
	}

	// 配置写入前统一清洗：解码再编码，非法行/字段被丢弃或回退到默认值。
	public static List<String> sanitizeAll(List<String> rows) {
		return encodeAll(decodeAll(rows));
	}

	public static HighlightPreset sanitize(HighlightPreset preset) {
		if (preset == null) {
			return new HighlightPreset("", false,
				TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT,
				TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, List.of());
		}
		String styleCode = preset.style() == null ? "" : preset.style().trim();
		String colorCode = preset.color() == null ? "" : preset.color().trim();
		String style = TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_ENTITY_HIGHLIGHT_PRESET_STYLES, styleCode)
			? styleCode : TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT;
		String color = TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_ENTITY_HIGHLIGHT_PRESET_COLORS, colorCode)
			? colorCode : TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT;
		return new HighlightPreset(
			sanitizeName(preset.name()),
			preset.enabled(),
			style,
			color,
			EntityHighlightMatcher.sanitizeSelectors(preset.entities()));
	}

	// 名称不能包含分隔符与换行；超长截断，避免一行配置被撑爆。
	public static String sanitizeName(String name) {
		if (name == null) {
			return "";
		}
		String sanitized = name.replace(FIELD_SEPARATOR, "/")
			.replace("\r", " ").replace("\n", " ").trim();
		// 按码点截断，避免把代理对（emoji 等）从中间切开。
		if (sanitized.codePointCount(0, sanitized.length()) > MAX_NAME_LENGTH) {
			sanitized = sanitized.substring(0, sanitized.offsetByCodePoints(0, MAX_NAME_LENGTH)).trim();
		}
		return sanitized;
	}

	private static List<String> splitEntities(String value) {
		if (value == null || value.isBlank()) {
			return List.of();
		}
		Set<String> entities = new LinkedHashSet<>();
		for (String part : value.split(ENTITY_SEPARATOR)) {
			String trimmed = part.trim();
			if (!trimmed.isEmpty()) {
				entities.add(trimmed);
			}
		}
		return List.copyOf(entities);
	}
}
