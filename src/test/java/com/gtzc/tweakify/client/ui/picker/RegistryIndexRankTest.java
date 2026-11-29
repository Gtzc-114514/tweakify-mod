package com.gtzc.tweakify.client.ui.picker;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 选择器搜索排序：完整 ID/路径/译名优先，其次前缀、包含，@命名空间 只匹配命名空间前缀。
 * 只测纯排序逻辑，不依赖注册表与客户端资源。
 */
class RegistryIndexRankTest {

	private static RegistryIndex.Entry entry(String id, String name) {
		return new RegistryIndex.Entry(RegistryIndex.Kind.ITEM, id, name,
			name.toLowerCase(Locale.ROOT), null);
	}

	@Test
	void exactIdPathAndNameRankFirst() {
		assertEquals(0, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "minecraft:stone"));
		assertEquals(0, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "stone"));
		assertEquals(0, RegistryIndex.rank(entry("minecraft:stone", "stone"), "stone"));
	}

	@Test
	void prefixRanksBeforeContains() {
		assertEquals(1, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "sto"));
		assertEquals(2, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "tone"));
	}

	@Test
	void namespaceQueryOnlyMatchesNamespacePrefix() {
		assertEquals(0, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "@minecraft"));
		assertEquals(-1, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "@other"));
	}

	@Test
	void emptyQueryMatchesEverything() {
		assertEquals(0, RegistryIndex.rank(entry("minecraft:stone", "Stone"), ""));
	}

	@Test
	void nonMatchingQueryIsRejected() {
		assertEquals(-1, RegistryIndex.rank(entry("minecraft:stone", "Stone"), "dirt"));
	}
}
