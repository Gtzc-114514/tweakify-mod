package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 陶罐取物的纯判定：只有服务端、潜行且陶罐里有物品时才接管。
 */
class DecoratedPotTakeRulesTest {

	@Test
	void onlyTakesWhenSneakingWithItemOnServer() {
		assertTrue(DecoratedPotTakeRules.shouldTake(false, true, true));
		assertFalse(DecoratedPotTakeRules.shouldTake(true, true, true), "client side must pass through");
		assertFalse(DecoratedPotTakeRules.shouldTake(false, false, true), "must require sneaking");
		assertFalse(DecoratedPotTakeRules.shouldTake(false, true, false), "empty pot must pass through");
	}
}
