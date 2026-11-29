package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 右键收割的配置接线：根开关归入功能标签，子设置挂在根开关下，
 * 默认值与「不需要锄头、默认开启范围收割、无饥饿/经验消耗」一致。
 */
class RightClickHarvestConfigTest {
	private static final List<String> SUB_OPTIONS = List.of(
		"rightClickHarvestRequireHoe", "rightClickHarvestRadius",
		"rightClickHarvestHungerLevel", "rightClickHarvestExperienceType");

	@Test
	void harvestIsFunctionRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("rightClickHarvest");
		assertNotNull(entry, "右键收割未登记到配置目录");
		assertTrue(entry.isRoot(), "右键收割必须是根开关");
		assertTrue(entry.command(), "右键收割应注册 /tweakify 命令");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("rightClickHarvest"),
			"右键收割必须归入功能标签");
	}

	@Test
	void everySubOptionHangsUnderHarvest() {
		for (String name : SUB_OPTIONS) {
			ConfigCatalog.Entry entry = ConfigCatalog.entryOf(name);
			assertNotNull(entry, "未登记右键收割子项: " + name);
			assertEquals("rightClickHarvest", entry.parent(), "右键收割子项必须挂在根开关下: " + name);
			assertFalse(entry.isRoot(), "右键收割子项不能是根开关: " + name);
			assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf(name),
				"右键收割子项必须归入功能标签: " + name);
		}
	}

	@Test
	void defaultsMatchHarvestBehavior() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertFalse(config.getBoolean("rightClickHarvest"), "右键收割默认应关闭");
		assertFalse(config.getBoolean("rightClickHarvestRequireHoe"), "默认不要求锄头");
		assertTrue(config.getBoolean("rightClickHarvestRadius"), "默认按锄头等级范围收割");
		assertEquals(TweakifyModConfig.HARVEST_HUNGER_NONE,
			config.getString("rightClickHarvestHungerLevel"), "默认无饥饿消耗");
		assertEquals(TweakifyModConfig.HARVEST_EXPERIENCE_NONE,
			config.getString("rightClickHarvestExperienceType"), "默认无经验结算");
	}

	@Test
	void supportedValuesCoverEveryOption() {
		assertTrue(TweakifyModConfig.SUPPORTED_HARVEST_HUNGER_LEVELS.containsAll(List.of(
			TweakifyModConfig.HARVEST_HUNGER_NONE, TweakifyModConfig.HARVEST_HUNGER_LOW,
			TweakifyModConfig.HARVEST_HUNGER_NORMAL, TweakifyModConfig.HARVEST_HUNGER_HIGH)));
		assertTrue(TweakifyModConfig.SUPPORTED_HARVEST_EXPERIENCE_TYPES.containsAll(List.of(
			TweakifyModConfig.HARVEST_EXPERIENCE_NONE, TweakifyModConfig.HARVEST_EXPERIENCE_COST,
			TweakifyModConfig.HARVEST_EXPERIENCE_REWARD)));
	}
}
