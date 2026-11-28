package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DismountEntityRulesTest {
	@Test
	void dismountsWhenEnabledAndSneaking() {
		assertTrue(DismountEntityRules.shouldDismount(true, true, true, true, false, false));
	}

	@Test
	void rejectsWhenSwitchIsOff() {
		assertFalse(DismountEntityRules.shouldDismount(false, true, true, true, false, false));
	}

	@Test
	void rejectsWithoutSneak() {
		assertFalse(DismountEntityRules.shouldDismount(true, false, true, true, false, false));
	}

	// 马、猪、骆驼等其它载具不参与卸载，保持原版交互。
	@Test
	void rejectsUnsupportedVehicles() {
		assertFalse(DismountEntityRules.shouldDismount(true, true, false, true, false, false));
	}

	@Test
	void rejectsEmptyVehicles() {
		assertFalse(DismountEntityRules.shouldDismount(true, true, true, false, false, false));
	}

	// 有玩家乘客时默认整辆跳过；开启「卸下玩家」后才连玩家一起卸下。
	@Test
	void playerPassengerSkipsVehicleUnlessAllowed() {
		assertFalse(DismountEntityRules.shouldDismount(true, true, true, true, true, false));
		assertTrue(DismountEntityRules.shouldDismount(true, true, true, true, true, true));
	}

	// 没有乘客时，即使「卸下玩家」开启也不触发。
	@Test
	void emptyVehicleIgnoresPlayerOption() {
		assertFalse(DismountEntityRules.shouldDismount(true, true, true, false, true, true));
	}

	@Test
	void nullEntityIsNotASupportedVehicle() {
		assertFalse(DismountEntityRules.isSupportedVehicle(null));
	}
}
