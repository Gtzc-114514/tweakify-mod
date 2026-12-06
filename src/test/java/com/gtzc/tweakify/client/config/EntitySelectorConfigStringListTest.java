package com.gtzc.tweakify.client.config;

import com.google.common.collect.ImmutableList;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntitySelectorConfigStringListTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void selectorListAcceptsSelectorSyntaxAndCompletesFromEntityRegistry() {
		EntitySelectorConfigStringList list = new EntitySelectorConfigStringList("test",
			ImmutableList.of("minecraft:zombie", "#minecraft:skeletons", "somemod:*", "*"));
		assertTrue(list.selectorSyntax());
		assertTrue(list.entityIds());
		assertSame(BuiltInRegistries.ENTITY_TYPE, list.registry());
		assertEquals(List.of("minecraft:zombie", "#minecraft:skeletons", "somemod:*", "*"),
			list.getStrings());
		// 图形选择器回填走 applyNewValueToConfig，临时列表必须可写。
		list.getStrings().set(0, "minecraft:skeleton");
		assertEquals("minecraft:skeleton", list.getStrings().get(0));
	}

	@Test
	void plainEntityListKeepsStrictRegistrySemantics() {
		EntityIdConfigStringList list = new EntityIdConfigStringList("test",
			ImmutableList.of("minecraft:zombie"));
		assertFalse(list.selectorSyntax());
		assertTrue(list.entityIds());
	}
}
