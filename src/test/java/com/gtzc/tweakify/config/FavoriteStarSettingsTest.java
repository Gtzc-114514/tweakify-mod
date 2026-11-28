package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 收藏星尺寸与颜色配置：颜色字符串解析、默认值与字段清洗。
 */
class FavoriteStarSettingsTest {
	@Test
	void parsesSixAndEightDigitColors() {
		assertEquals(Integer.valueOf(0xFFFFD45E), TweakifyModConfig.parseArgbColor("#FFFFD45E"));
		assertEquals(Integer.valueOf(0x12345678), TweakifyModConfig.parseArgbColor("#12345678"));
		assertEquals(Integer.valueOf(0xFFFFD45E), TweakifyModConfig.parseArgbColor("FFFFD45E"));
		assertEquals(Integer.valueOf(0xFFFFD45E), TweakifyModConfig.parseArgbColor("ffd45e"));
		assertNull(TweakifyModConfig.parseArgbColor(null));
		assertNull(TweakifyModConfig.parseArgbColor(""));
		assertNull(TweakifyModConfig.parseArgbColor("#12345"));
		assertNull(TweakifyModConfig.parseArgbColor("#GGGGGG"));
	}

	@Test
	void normalizesColorsAndFallsBack() {
		assertEquals("#FFFFD45E", TweakifyModConfig.normalizeArgbColor("ffd45e",
			TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR));
		assertEquals("#12345678", TweakifyModConfig.normalizeArgbColor("#12345678",
			TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR));
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR,
			TweakifyModConfig.normalizeArgbColor("not-a-color", TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR));
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR,
			TweakifyModConfig.normalizeArgbColor(null, TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR));
	}

	@Test
	void defaultsAndSanitizersCoverSizeAndColors() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_STAR_SIZE, config.general.favoriteStarSize);
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR, config.general.favoriteStarColor);
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR, config.general.favoriteEmptyStarColor);
		assertEquals("", config.general.hotkeyOpenFavoritesGui);
		assertEquals("", config.general.hotkeyFavoriteSystem);

		config.general.favoriteStarSize = TweakifyModConfig.MAX_FAVORITE_STAR_SIZE + 10;
		config.general.favoriteStarColor = "bad-color";
		config.general.favoriteEmptyStarColor = null;
		config.general.sanitize();
		assertEquals(TweakifyModConfig.MAX_FAVORITE_STAR_SIZE, config.general.favoriteStarSize);
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR, config.general.favoriteStarColor);
		assertEquals(TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR,
			config.general.favoriteEmptyStarColor);

		config.general.favoriteStarSize = TweakifyModConfig.MIN_FAVORITE_STAR_SIZE - 10;
		config.general.sanitize();
		assertEquals(TweakifyModConfig.MIN_FAVORITE_STAR_SIZE, config.general.favoriteStarSize);
	}
}
