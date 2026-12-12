package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的条目选择器的配置接线：根开关归入通用标签（未登记分类即通用），默认开启；
 * 实体条目统一使用物品图标，不再提供“选择器显示实体模型”子项。
 */
class BetterRegistryPickerConfigTest {

	@Test
	void pickerIsGeneralRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("betterRegistryPicker");
		assertNotNull(entry, "更好的条目选择器未登记到配置目录");
		assertTrue(entry.isRoot(), "更好的条目选择器必须是根开关");
		assertFalse(entry.command(), "更好的条目选择器不需要 /tweakify 命令");
		assertNull(ConfigCatalog.tabOf("betterRegistryPicker"), "更好的条目选择器应归入通用标签");
	}

	@Test
	void entityModelsOptionRemoved() {
		assertNull(ConfigCatalog.entryOf("registryPickerEntityModels"),
			"选择器显示实体模型配置项应已移除");
	}

	@Test
	void pickerDefaultsToEnabled() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.getBoolean("betterRegistryPicker"), "更好的条目选择器默认应开启");
	}
}
