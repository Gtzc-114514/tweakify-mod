package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的骨粉的扩展子项：对齐 Universal Bone Meal 的方块行为必须全部登记为
 * 「更好的骨粉」的子设置，并且默认开启。
 */
class BetterBoneMealSubOptionsTest {
	private static final List<String> EXTENDED_BEHAVIORS = List.of(
		"boneMealCactus", "boneMealVines", "boneMealNetherWart", "boneMealLilyPads",
		"boneMealDeadBushes", "boneMealCorals", "boneMealChorus", "boneMealMycelium",
		"boneMealDirt", "boneMealPodzol", "boneMealSporeBlossoms");

	@Test
	void everyBehaviorIsRegisteredUnderBetterBoneMeal() {
		for (String name : EXTENDED_BEHAVIORS) {
			ConfigCatalog.Entry entry = ConfigCatalog.entryOf(name);
			assertNotNull(entry, "未登记骨粉子项: " + name);
			assertEquals("betterBoneMeal", entry.parent(), "骨粉子项必须挂在更好的骨粉下: " + name);
			assertFalse(entry.isRoot(), "骨粉子项不能是根开关: " + name);
			assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf(name),
				"骨粉子项必须归入功能标签: " + name);
		}
	}

	@Test
	void everyBehaviorDefaultsToEnabled() {
		TweakifyModConfig config = new TweakifyModConfig();
		for (String name : EXTENDED_BEHAVIORS) {
			assertTrue(config.getBoolean(name), "骨粉子项默认应开启: " + name);
		}
	}
}
