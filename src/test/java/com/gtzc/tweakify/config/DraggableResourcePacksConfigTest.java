package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 可拖动资源包的配置接线：根开关归入通用标签，默认开启。
 */
class DraggableResourcePacksConfigTest {
	@Test
	void optionIsRegisteredAsGeneralRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("draggableResourcePacks");
		assertNotNull(entry, "可拖动资源包未登记到配置目录");
		assertTrue(entry.isRoot(), "可拖动资源包必须是根开关");
		assertFalse(entry.command(), "界面行为开关不需要注册命令");
		// 通用标签的根节点不登记分类，tabOf 返回 null 即归入「通用」。
		assertNull(ConfigCatalog.tabOf("draggableResourcePacks"), "可拖动资源包必须归入通用标签");
	}

	@Test
	void defaultsToEnabled() {
		assertTrue(new TweakifyModConfig().general.draggableResourcePacks,
			"可拖动资源包默认开启");
	}
}
