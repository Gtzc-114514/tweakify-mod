package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 高亮预设编码器：行格式、非法行丢弃、字段收敛与数量上限。
 */
class HighlightPresetCodecTest {

	@Test
	void encodeDecodeRoundTripsPresets() {
		List<HighlightPreset> presets = List.of(
			new HighlightPreset("掉落物", true, "rainbow", "yellow",
				List.of("minecraft:item", "minecraft:*", "#minecraft:skeletons")),
			new HighlightPreset("", false, "inherit", "inherit", List.of()));

		List<String> rows = HighlightPresetCodec.encodeAll(presets);
		assertEquals(2, rows.size());
		assertEquals(presets, HighlightPresetCodec.decodeAll(rows));
		assertEquals(2, HighlightPresetCodec.encodeAll(
			java.util.Arrays.asList(presets.get(0), null, presets.get(1))).size(),
			"null 预设项应被跳过");
	}

	@Test
	void malformedRowsAreDropped() {
		List<HighlightPreset> presets = HighlightPresetCodec.decodeAll(List.of(
			"", "only-a-name", "name|1|outline|red", "name|1|outline|red|"));

		assertEquals(1, presets.size(), "only the complete row survives");
		assertEquals("name", presets.get(0).name());
		assertTrue(presets.get(0).entities().isEmpty());
	}

	@Test
	void sanitizeFallsBackToInheritAndNormalizesSelectors() {
		HighlightPreset sanitized = HighlightPresetCodec.sanitize(new HighlightPreset(
			"  bad|name  ", true, "not-a-style", "not-a-color",
			List.of("cow", "minecraft:cow", "bad id!", "minecraft:*", "#minecraft:zombies")));

		assertEquals("bad/name", sanitized.name(), "分隔符不能出现在名称里");
		assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, sanitized.style());
		assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, sanitized.color());
		assertEquals(List.of("minecraft:cow", "minecraft:*", "#minecraft:zombies"),
			sanitized.entities());
	}

	@Test
	void nameIsTrimmedAndTruncated() {
		String longName = "x".repeat(HighlightPresetCodec.MAX_NAME_LENGTH + 20);
		assertEquals(HighlightPresetCodec.MAX_NAME_LENGTH,
			HighlightPresetCodec.sanitizeName(longName).length());
		assertEquals("", HighlightPresetCodec.sanitizeName(null));
		assertEquals("a b", HighlightPresetCodec.sanitizeName("  a\nb  "));
		// 非 BMP 字符不能被截断成半个代理对。
		String emojiName = "😀".repeat(HighlightPresetCodec.MAX_NAME_LENGTH + 5);
		String truncated = HighlightPresetCodec.sanitizeName(emojiName);
		assertEquals(HighlightPresetCodec.MAX_NAME_LENGTH,
			truncated.codePointCount(0, truncated.length()));
	}

	@Test
	void recordIgnoresNullEntityEntries() {
		HighlightPreset preset = new HighlightPreset("p", true, "outline", "red",
			java.util.Arrays.asList("minecraft:item", null));

		assertEquals(List.of("minecraft:item"), preset.entities());
	}

	@Test
	void decodeIsTolerantOfBooleanSpellings() {
		assertTrue(HighlightPresetCodec.decode("p|1|outline|red|cow").enabled());
		assertTrue(HighlightPresetCodec.decode("p|true|outline|red|cow").enabled());
		assertFalse(HighlightPresetCodec.decode("p|0|outline|red|cow").enabled());
		assertNull(HighlightPresetCodec.decode(null));
	}

	@Test
	void decodeTrimsStyleAndColor() {
		HighlightPreset preset = HighlightPresetCodec.decode("p|1| outline | red |cow");

		assertNotNull(preset);
		assertEquals("outline", preset.style());
		assertEquals("red", preset.color());
	}

	@Test
	void presetCountIsCapped() {
		List<HighlightPreset> presets = new java.util.ArrayList<>();
		for (int i = 0; i < HighlightPresetCodec.MAX_PRESETS + 5; i++) {
			presets.add(new HighlightPreset("p" + i, true, "inherit", "inherit", List.of()));
		}

		assertEquals(HighlightPresetCodec.MAX_PRESETS, HighlightPresetCodec.encodeAll(presets).size());
		assertEquals(HighlightPresetCodec.MAX_PRESETS,
			HighlightPresetCodec.decodeAll(HighlightPresetCodec.encodeAll(presets)).size());
	}
}
