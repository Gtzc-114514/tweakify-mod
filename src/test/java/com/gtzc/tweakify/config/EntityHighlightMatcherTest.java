package com.gtzc.tweakify.config;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 实体高亮选择器的解析与匹配：精确 ID、命名空间通配与实体标签。
 * 标签数据在单测环境可能未加载，因此标签只断言“可解析且不抛异常”。
 */
class EntityHighlightMatcherTest {

	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void normalizeSelectorCoversAllSyntaxes() {
		assertEquals("minecraft:cow", EntityHighlightMatcher.normalizeSelector("cow"));
		assertEquals("modid:entity", EntityHighlightMatcher.normalizeSelector("  modid:entity  "));
		assertEquals("minecraft:*", EntityHighlightMatcher.normalizeSelector("minecraft:*"));
		assertEquals("*", EntityHighlightMatcher.normalizeSelector("*"));
		assertEquals("#minecraft:skeletons", EntityHighlightMatcher.normalizeSelector("#skeletons"));
		assertEquals("#minecraft:skeletons", EntityHighlightMatcher.normalizeSelector("#minecraft:skeletons"));
		assertNull(EntityHighlightMatcher.normalizeSelector("bad id!"));
		assertNull(EntityHighlightMatcher.normalizeSelector("modid:"));
		assertNull(EntityHighlightMatcher.normalizeSelector(null));
		assertNull(EntityHighlightMatcher.normalizeSelector("   "));
	}

	@Test
	void sanitizeSelectorsKeepsOrderAndDropsInvalidEntries() {
		List<String> sanitized = EntityHighlightMatcher.sanitizeSelectors(List.of(
			"cow", "minecraft:cow", "bad id!", "minecraft:*", "#minecraft:skeletons", "*"));

		assertEquals(List.of("minecraft:cow", "minecraft:*", "#minecraft:skeletons", "*"), sanitized);
		assertTrue(EntityHighlightMatcher.sanitizeSelectors(null).isEmpty());
	}

	@Test
	void exactIdsAndNamespaceWildcardsMatch() {
		EntityHighlightMatcher exact = EntityHighlightMatcher.of(List.of("cow"));
		assertTrue(exact.matches(EntityTypes.COW));
		assertFalse(exact.matches(EntityTypes.ZOMBIE));

		EntityHighlightMatcher wildcard = EntityHighlightMatcher.of(List.of("minecraft:*"));
		assertTrue(wildcard.matches(EntityTypes.COW));
		assertTrue(wildcard.matches(EntityTypes.ZOMBIE));

		EntityHighlightMatcher otherNamespace = EntityHighlightMatcher.of(List.of("othermod:*"));
		assertFalse(otherNamespace.matches(EntityTypes.COW));

		EntityHighlightMatcher all = EntityHighlightMatcher.of(List.of("*"));
		assertTrue(all.matches(EntityTypes.COW));
		assertTrue(all.matches(EntityTypes.ZOMBIE));
	}

	// 标签项在没有标签数据时应按未命中处理，不能把异常带进渲染循环。
	@Test
	void tagSelectorsAreParsedWithoutThrowing() {
		EntityHighlightMatcher tags = EntityHighlightMatcher.of(List.of(
			"#minecraft:skeletons", "#minecraft:zombies", "#othermod:anything"));

		assertFalse(tags.isEmpty());
		assertDoesNotThrowOnMatch(tags, EntityTypes.SKELETON);
	}

	@Test
	void emptyMatcherNeverMatches() {
		assertTrue(EntityHighlightMatcher.of(List.of()).isEmpty());
		assertFalse(EntityHighlightMatcher.EMPTY.matches(EntityTypes.COW));
		assertFalse(EntityHighlightMatcher.EMPTY.matches(null));
	}

	// 标签依赖数据包重载，调用方据此跳过长期缓存。
	@Test
	void usesTagsOnlyWhenATagSelectorIsPresent() {
		assertFalse(EntityHighlightMatcher.of(List.of("minecraft:cow", "minecraft:*")).usesTags());
		assertTrue(EntityHighlightMatcher.of(List.of("#minecraft:skeletons")).usesTags());
	}

	private static void assertDoesNotThrowOnMatch(EntityHighlightMatcher matcher, EntityType<?> type) {
		try {
			matcher.matches(type);
		} catch (RuntimeException | LinkageError e) {
			throw new AssertionError("tag matching must not throw in a registry-only test environment", e);
		}
	}
}
