package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的指令了解的配置接线：根开关归入功能标签并注册命令，
 * 子指令用法作为子设置挂在根开关下，两者默认开启。
 */
class CommandUsageHintConfigTest {

	@Test
	void hintIsFunctionRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("commandUsageHint");
		assertNotNull(entry, "更好的指令了解未登记到配置目录");
		assertTrue(entry.isRoot(), "更好的指令了解必须是根开关");
		assertTrue(entry.command(), "更好的指令了解应注册 /tweakify 命令");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("commandUsageHint"),
			"更好的指令了解必须归入功能标签");
	}

	@Test
	void subcommandsHangUnderHint() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("commandUsageHintSubcommands");
		assertNotNull(entry, "子指令用法未登记到配置目录");
		assertEquals("commandUsageHint", entry.parent(), "子指令用法必须挂在根开关下");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("commandUsageHintSubcommands"),
			"子指令用法必须归入功能标签");
	}

	@Test
	void defaultsToEnabled() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.getBoolean("commandUsageHint"), "更好的指令了解默认应开启");
		assertTrue(config.getBoolean("commandUsageHintSubcommands"), "子指令用法默认应开启");
	}
}
