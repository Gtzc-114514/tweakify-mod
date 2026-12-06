package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.client.config.EntityHighlightColor;
import com.gtzc.tweakify.client.config.EntityHighlightPresetColor;
import com.gtzc.tweakify.client.config.EntityHighlightPresetStyle;
import com.gtzc.tweakify.client.config.EntityHighlightStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 实体高亮的纯逻辑：闪烁相位、彩虹/呼吸动画、预设样式/颜色继承与距离判定。
 * 配置命中判定依赖客户端世界，留给实机回归；这里只固定可判别的分档。
 */
class EntityHighlightStateTest {

	@Test
	void blinkPhaseIsHalfOnHalfOff() {
		assertTrue(EntityHighlightState.isBlinkOn(0, 40));
		assertTrue(EntityHighlightState.isBlinkOn(19, 40));
		assertFalse(EntityHighlightState.isBlinkOn(20, 40));
		assertFalse(EntityHighlightState.isBlinkOn(39, 40));
		assertTrue(EntityHighlightState.isBlinkOn(40, 40), "跨周期后重新亮起");
	}

	@Test
	void blinkPeriodIsClamped() {
		assertTrue(EntityHighlightState.isBlinkOn(0, 0), "周期夹紧到最小值 10");
		assertFalse(EntityHighlightState.isBlinkOn(5, 0), "最小周期 10 的前半为 5 tick");
		assertTrue(EntityHighlightState.isBlinkOn(0, 9999), "超大周期夹紧到 200");
	}

	@Test
	void outlineColorsMapFromConfigCodes() {
		assertEquals(0, EntityHighlightColor.argbOf("vanilla"), "vanilla 交给原版队伍色");
		assertEquals(0xFFFF5555, EntityHighlightColor.argbOf("red"));
		assertEquals(0xFFFFFFFF, EntityHighlightColor.argbOf("white"));
		assertEquals(0, EntityHighlightColor.argbOf("unknown"), "未知取值回退 vanilla");
	}

	// 预设样式：inherit 解析到全局样式，其余直接覆盖；全局非法值回退常亮。
	@Test
	void presetStyleInheritsGlobalAndOverridesIt() {
		assertEquals(EntityHighlightStyle.RAINBOW,
			EntityHighlightPresetStyle.resolve("inherit", "rainbow"));
		assertEquals(EntityHighlightStyle.PULSE,
			EntityHighlightPresetStyle.resolve("pulse", "outline"));
		assertEquals(EntityHighlightStyle.OUTLINE,
			EntityHighlightPresetStyle.resolve("inherit", "unknown"),
			"全局样式非法时必须回退常亮");
		assertEquals(EntityHighlightStyle.OUTLINE,
			EntityHighlightPresetStyle.resolve("unknown", "outline"),
			"未知预设样式按 inherit 处理");
	}

	// 预设颜色：inherit 解析到全局颜色；vanilla 返回 0 表示保留原版队伍色。
	@Test
	void presetColorInheritsGlobalPalette() {
		assertEquals(0, EntityHighlightPresetColor.argb("inherit", "vanilla"));
		assertEquals(0xFFFF5555, EntityHighlightPresetColor.argb("inherit", "red"));
		assertEquals(0xFF55FF55, EntityHighlightPresetColor.argb("green", "red"));
		assertEquals(0, EntityHighlightPresetColor.argb("vanilla", "red"));
		assertEquals(0xFFFF5555, EntityHighlightPresetColor.argb("unknown", "red"),
			"未知预设颜色按 inherit 处理，解析到全局红色");
	}

	// 彩虹：周期内色相变化，始终保持不透明，跨周期回到起点。
	@Test
	void rainbowCyclesAndStaysOpaque() {
		int first = EntityHighlightState.rainbowColor(0.0F);
		int second = EntityHighlightState.rainbowColor(15.0F);

		assertNotEquals(first, second, "四分之一周期后颜色必须变化");
		assertEquals(0xFF, first >>> 24, "彩虹色必须完全不透明");
		assertEquals(first, EntityHighlightState.rainbowColor(60.0F), "一个周期后回到起点");
	}

	// 呼吸：保留色相，只改变亮度；红色通道在亮度峰值明显更亮。
	@Test
	void pulseKeepsHueAndVariesBrightness() {
		int base = 0xFFFF0000;
		int brightest = EntityHighlightState.pulseColor(base, 10.0F);
		int dimmest = EntityHighlightState.pulseColor(base, 30.0F);

		assertEquals(0xFF, brightest >>> 24, "呼吸色必须完全不透明");
		assertTrue((brightest >>> 16 & 0xFF) > (dimmest >>> 16 & 0xFF),
			"亮度峰值时红色通道必须更亮");
		assertEquals(0, brightest & 0xFF, "纯红色不应出现蓝色通道");
	}

	// 距离上限：0 表示不限制；平方距离恰好等于上限时仍然生效。
	@Test
	void rangeLimitTreatsZeroAsUnlimited() {
		assertTrue(EntityHighlightState.withinRange(9999.0, 0));
		assertTrue(EntityHighlightState.withinRange(64.0, 8));
		assertFalse(EntityHighlightState.withinRange(64.1, 8));
	}
}
