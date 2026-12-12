package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 兼容分区：Jade 兼容项的默认值、间距夹紧与标签归属。
 */
class CompatConfigTest {
	@Test
	void defaultsMatchFeatureIntent() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.compat.jadeTabListCompat);
		assertEquals(TweakifyModConfig.DEFAULT_JADE_TAB_LIST_GAP, config.compat.jadeTabListGap);
	}

	@Test
	void sanitizeClampsGapToConfiguredRange() {
		TweakifyModConfig config = new TweakifyModConfig();
		config.compat.jadeTabListGap = TweakifyModConfig.MAX_JADE_TAB_LIST_GAP + 10;
		assertTrue(config.compat.sanitize());
		assertEquals(TweakifyModConfig.MAX_JADE_TAB_LIST_GAP, config.compat.jadeTabListGap);

		config.compat.jadeTabListGap = TweakifyModConfig.MIN_JADE_TAB_LIST_GAP - 10;
		assertTrue(config.compat.sanitize());
		assertEquals(TweakifyModConfig.MIN_JADE_TAB_LIST_GAP, config.compat.jadeTabListGap);

		config.compat.jadeTabListGap = TweakifyModConfig.DEFAULT_JADE_TAB_LIST_GAP;
		assertFalse(config.compat.sanitize());
	}

	@Test
	void jadeEntriesLiveInCompatTab() {
		ConfigCatalog.Entry root = ConfigCatalog.entryOf("jadeTabListCompat");
		ConfigCatalog.Entry gap = ConfigCatalog.entryOf("jadeTabListGap");
		assertNotNull(root);
		assertNotNull(gap);
		assertEquals(ConfigCatalog.Tab.COMPAT, ConfigCatalog.tabOf("jadeTabListCompat"));
		assertEquals(ConfigCatalog.Tab.COMPAT, ConfigCatalog.tabOf("jadeTabListGap"));
		assertEquals("jadeTabListCompat", gap.parent());
		assertTrue(root.command(), "root toggle should be switchable via /tweakify");
	}
}
