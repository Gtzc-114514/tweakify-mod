package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.TweakifyModTestSupport;
import com.gtzc.tweakify.config.TweakifyModConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置行收藏星的几何边界：行宽不足时隐藏（返回 -1），而不是夹到重置按钮上方造成重叠。
 *
 * <p>与“重置按钮/控件预留”相关的布局断言在 ui 包的 {@code TweakifyModConfigScreenTest}。
 */
class FavoriteStarRendererTest {

	@Test
	void starIsHiddenWhenRowCannotFitIt() {
		int rowX = 10;
		int rowWidth = 200;
		int controlsRight = 100;
		int starX = FavoriteStarRenderer.rowStarX(controlsRight);
		int fitsWidth = starX + FavoriteStarRenderer.SIZE + 2 - rowX;
		assertEquals(starX, FavoriteStarRenderer.starXIfFits(controlsRight, rowX, fitsWidth),
			"star fits exactly when its right edge touches the row margin");
		assertEquals(-1, FavoriteStarRenderer.starXIfFits(controlsRight, rowX, fitsWidth - 1),
			"one pixel less must hide the star");
		assertEquals(-1, FavoriteStarRenderer.starXIfFits(9999, rowX, rowWidth),
			"buttons overflowing the row must hide the star");
		assertEquals(-1, FavoriteStarRenderer.starXIfFits(controlsRight, rowX, 20),
			"extremely narrow rows must hide the star");
	}

	@Test
	void starSizeFollowsConfigAndDrivesGeometry() {
		TweakifyModConfig previous = TweakifyMod.config();
		TweakifyModConfig config = new TweakifyModConfig();
		config.general.favoriteStarSize = 22;
		TweakifyModTestSupport.installConfig(config);
		try {
			assertEquals(22, FavoriteStarRenderer.starSize());
			assertEquals(40 - 22 - 2, FavoriteStarRenderer.worldStarX(40));
			assertEquals(100 + (32 - 22) / 2, FavoriteStarRenderer.worldStarY(100));
			int controlsRight = 100;
			int rowX = 10;
			int starX = FavoriteStarRenderer.rowStarX(controlsRight);
			int fitsWidth = starX + 22 + 2 - rowX;
			assertEquals(starX, FavoriteStarRenderer.starXIfFits(controlsRight, rowX, fitsWidth));
			assertEquals(-1, FavoriteStarRenderer.starXIfFits(controlsRight, rowX, fitsWidth - 1));
		} finally {
			TweakifyModTestSupport.installConfig(previous);
		}
	}

	@Test
	void starSizeIsClampedBeforeUse() {
		TweakifyModConfig previous = TweakifyMod.config();
		TweakifyModConfig config = new TweakifyModConfig();
		TweakifyModTestSupport.installConfig(config);
		try {
			config.general.favoriteStarSize = 99;
			assertEquals(TweakifyModConfig.MAX_FAVORITE_STAR_SIZE, FavoriteStarRenderer.starSize());
			config.general.favoriteStarSize = 0;
			assertEquals(TweakifyModConfig.MIN_FAVORITE_STAR_SIZE, FavoriteStarRenderer.starSize());
		} finally {
			TweakifyModTestSupport.installConfig(previous);
		}
	}

	@Test
	void worldAndSourceJumpGuardsFollowSubSwitches() {
		TweakifyModConfig previous = TweakifyMod.config();
		TweakifyModConfig config = new TweakifyModConfig();
		TweakifyModTestSupport.installConfig(config);
		try {
			assertTrue(FavoriteStarRenderer.worldFavoritesEnabled());
			assertTrue(FavoriteStarRenderer.sourceJumpEnabled());
			config.general.favoriteWorlds = false;
			config.general.favoriteSourceJump = false;
			assertFalse(FavoriteStarRenderer.worldFavoritesEnabled());
			assertFalse(FavoriteStarRenderer.sourceJumpEnabled());
			config.general.favoriteSystem = false;
			assertFalse(FavoriteStarRenderer.worldFavoritesEnabled(),
				"the master switch must disable world favorites as well");
		} finally {
			TweakifyModTestSupport.installConfig(previous);
		}
	}
}
