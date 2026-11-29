package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的条目选择器的配置接线：根开关归入通用标签（未登记分类即通用），
 * 实体模型预览作为子设置挂在根开关下，两者默认开启。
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
	void entityModelsHangsUnderPicker() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("registryPickerEntityModels");
		assertNotNull(entry, "实体模型预览未登记到配置目录");
		assertEquals("betterRegistryPicker", entry.parent(), "实体模型预览必须挂在选择器根开关下");
		assertNull(ConfigCatalog.tabOf("registryPickerEntityModels"), "实体模型预览应归入通用标签");
	}

	@Test
	void pickerDefaultsToEnabled() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.getBoolean("betterRegistryPicker"), "更好的条目选择器默认应开启");
		assertTrue(config.getBoolean("registryPickerEntityModels"), "实体模型预览默认应开启");
	}
}
