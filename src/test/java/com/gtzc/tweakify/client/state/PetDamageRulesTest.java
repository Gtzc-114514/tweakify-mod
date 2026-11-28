package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 关闭宠物伤害的判定：总开关、已有主人状态与“仅主人伤害”子项的组合。
 */
class PetDamageRulesTest {
	@Test
	void masterSwitchAndOwnedStateAreRequired() {
		assertFalse(PetDamageRules.shouldBlock(false, true, true, true),
			"总开关关闭时不能拦截伤害");
		assertFalse(PetDamageRules.shouldBlock(true, false, false, true),
			"没有主人的生物不属于宠物/坐骑");
	}

	@Test
	void ownerOnlyBlocksOnlyOwnerDamage() {
		assertTrue(PetDamageRules.shouldBlock(true, true, true, true),
			"主人的伤害必须被拦截");
		assertFalse(PetDamageRules.shouldBlock(true, true, true, false),
			"仅主人伤害模式下不能拦截其他来源");
	}

	@Test
	void fullImmunityBlocksEverySource() {
		assertTrue(PetDamageRules.shouldBlock(true, false, true, true));
		assertTrue(PetDamageRules.shouldBlock(true, false, true, false),
			"关闭仅主人伤害后，所有伤害来源都应被拦截");
	}
}
