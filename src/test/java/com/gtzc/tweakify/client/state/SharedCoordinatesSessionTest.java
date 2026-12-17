package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 共享坐标会话状态：待处理邀请/请求的匹配、过期与可信管理员名单。
 */
class SharedCoordinatesSessionTest {

	@AfterEach
	void clearState() {
		SharedCoordinatesSession.clear();
	}

	@Test
	void pendingInviteMatchesTargetAndExpires() {
		long now = 1_000_000L;
		SharedCoordinatesSession.addPendingInvite("Alex", now);
		assertTrue(SharedCoordinatesSession.hasPendingInvite("alex", now + 1000L));
		assertFalse(SharedCoordinatesSession.consumePendingInvite("Steve", now + 1000L));
		assertTrue(SharedCoordinatesSession.consumePendingInvite("ALEX", now + 1000L));
		assertFalse(SharedCoordinatesSession.consumePendingInvite("Alex", now + 1000L),
			"invite is single-use");

		SharedCoordinatesSession.addPendingInvite("Alex", now);
		assertFalse(SharedCoordinatesSession.hasPendingInvite("Alex", now + SharedCoordinatesSession.INVITE_TTL_MILLIS));
	}

	@Test
	void pendingRequestConsumesOnlyExpectedAdmin() {
		long now = 2_000_000L;
		SharedCoordinatesSession.addPendingRequest("Admin", now);
		assertFalse(SharedCoordinatesSession.consumePendingRequest("Other", now + 1000L));
		assertTrue(SharedCoordinatesSession.consumePendingRequest("admin", now + 1000L));
		assertFalse(SharedCoordinatesSession.consumePendingRequest("Admin", now + 1000L));
	}

	@Test
	void receivedInviteChecksCoordinatesDimensionAndExpiry() {
		long now = 3_000_000L;
		SharedCoordinatesSession.rememberReceivedInvite("Admin", 1.234, 2.0, -3.456,
			"minecraft:overworld", now);
		assertFalse(SharedCoordinatesSession.consumeReceivedInvite("Admin", 1.23, 2.0, -3.46,
			"minecraft:the_nether", now + 1000L), "dimension must match");
		assertFalse(SharedCoordinatesSession.consumeReceivedInvite("Admin", 9.0, 2.0, -3.46,
			"minecraft:overworld", now + 1000L), "coordinates must match");
		assertTrue(SharedCoordinatesSession.consumeReceivedInvite("admin", 1.234, 2.0, -3.456,
			"minecraft:overworld", now + 1000L));
		assertFalse(SharedCoordinatesSession.consumeReceivedInvite("Admin", now + 1000L),
			"invite is single-use");

		SharedCoordinatesSession.rememberReceivedInvite("Admin", 1, 2, 3, "minecraft:overworld", now);
		assertFalse(SharedCoordinatesSession.consumeReceivedInvite("Admin",
			now + SharedCoordinatesSession.INVITE_TTL_MILLIS));
	}

	@Test
	void trustedAdminExpiresAndClears() {
		long now = 4_000_000L;
		SharedCoordinatesSession.trustAdmin("Admin", now);
		assertTrue(SharedCoordinatesSession.isTrustedAdmin("admin", now + 1000L));
		assertFalse(SharedCoordinatesSession.isTrustedAdmin("Admin",
			now + SharedCoordinatesSession.TRUST_TTL_MILLIS));
		SharedCoordinatesSession.trustAdmin("Admin", now);
		SharedCoordinatesSession.clear();
		assertFalse(SharedCoordinatesSession.isTrustedAdmin("Admin", now + 1000L));
	}

	@Test
	void integratedAdminsReplaceRefreshesAndExpires() {
		long now = 5_000_000L;
		SharedCoordinatesSession.replaceIntegratedAdmins(List.of("Admin", "Helper"), now);
		assertTrue(SharedCoordinatesSession.isTrustedAdmin("admin", now + 1000L));
		SharedCoordinatesSession.replaceIntegratedAdmins(List.of("Helper"), now + 2000L);
		assertFalse(SharedCoordinatesSession.isTrustedAdmin("Admin", now + 3000L),
			"removed or demoted admin must not stay trusted");
		assertTrue(SharedCoordinatesSession.isTrustedAdmin("helper", now + 3000L));
		long later = now + SharedCoordinatesSession.TRUST_TTL_MILLIS * 2;
		SharedCoordinatesSession.replaceIntegratedAdmins(List.of("Helper"), later);
		assertTrue(SharedCoordinatesSession.isTrustedAdmin("Helper", later + 1000L));
		assertFalse(SharedCoordinatesSession.isTrustedAdmin("Helper", later + SharedCoordinatesSession.TRUST_TTL_MILLIS + 1000L),
			"unrefreshed integrated admin entry still expires");
	}
}
