package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的指令了解的配置接线：根开关归入功能标签并注册命令，
 * 指令用途与指令注释作为子设置挂在根开关下。
 */
class CommandUsageHintConfigTest {

	@Test
	void rootIsFunctionRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("betterCommandHints");
		assertNotNull(entry, "更好的指令了解未登记到配置目录");
		assertTrue(entry.isRoot(), "更好的指令了解必须是根开关");
		assertTrue(entry.command(), "更好的指令了解应注册 /tweakify 命令");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("betterCommandHints"),
			"更好的指令了解必须归入功能标签");
	}

	@Test
	void usageMovedUnderRoot() {
		ConfigCatalog.Entry usage = ConfigCatalog.entryOf("commandUsageHint");
		assertNotNull(usage, "指令用途未登记到配置目录");
		assertEquals("betterCommandHints", usage.parent(), "指令用途必须迁移到更好的指令了解的子设置");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("commandUsageHint"));
		ConfigCatalog.Entry subcommands = ConfigCatalog.entryOf("commandUsageHintSubcommands");
		assertNotNull(subcommands);
		assertEquals("commandUsageHint", subcommands.parent());
	}

	@Test
	void annotationAndStylesHangUnderRoot() {
		ConfigCatalog.Entry annotation = ConfigCatalog.entryOf("commandAnnotation");
		assertNotNull(annotation, "指令注释未登记到配置目录");
		assertEquals("betterCommandHints", annotation.parent());
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("commandAnnotation"));
		for (String child : new String[] {
			"commandAnnotationOrder", "commandAnnotationLayout", "commandAnnotationRows",
			"commandAnnotationEnglishNormalColor", "commandAnnotationEnglishSelectedColor",
			"commandAnnotationEnglishItalic", "commandAnnotationChineseNormalColor",
			"commandAnnotationChineseSelectedColor", "commandAnnotationChineseItalic",
			"commandAnnotationCustomLabels"}) {
			ConfigCatalog.Entry entry = ConfigCatalog.entryOf(child);
			assertNotNull(entry, child + " 未登记到配置目录");
			assertEquals("commandAnnotation", entry.parent(), child + " 必须挂在指令注释下");
		}
	}

	@Test
	void defaultsMatchReference() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.getBoolean("betterCommandHints"), "更好的指令了解默认应开启");
		assertTrue(config.getBoolean("commandUsageHint"), "指令用途默认应开启");
		assertTrue(config.getBoolean("commandUsageHintSubcommands"));
		assertFalse(config.getBoolean("commandAnnotation"), "指令注释默认关闭");
		assertEquals("english_first", config.getString("commandAnnotationOrder"));
		assertEquals("compact", config.getString("commandAnnotationLayout"));
		assertEquals("ten", config.getString("commandAnnotationRows"));
		assertEquals("aqua", config.getString("commandAnnotationEnglishNormalColor"));
		assertEquals("yellow", config.getString("commandAnnotationEnglishSelectedColor"));
		assertEquals("green", config.getString("commandAnnotationChineseNormalColor"));
		assertEquals("yellow", config.getString("commandAnnotationChineseSelectedColor"));
		assertFalse(config.getBoolean("commandAnnotationEnglishItalic"));
		assertFalse(config.getBoolean("commandAnnotationChineseItalic"));
	}

	@Test
	void newFeaturesAreFunctionRoots() {
		for (String name : new String[] {"decoratedPotTakeItem", "sharedCoordinates"}) {
			ConfigCatalog.Entry entry = ConfigCatalog.entryOf(name);
			assertNotNull(entry, name + " 未登记到配置目录");
			assertTrue(entry.isRoot());
			assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf(name));
			assertFalse(new TweakifyModConfig().getBoolean(name), name + " 默认应关闭");
		}
	}
}
