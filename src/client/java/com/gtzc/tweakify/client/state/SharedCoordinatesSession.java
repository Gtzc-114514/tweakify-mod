package com.gtzc.tweakify.client.state;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 共享坐标的会话级状态（纯逻辑，便于单测）：待处理邀请、待响应请求、
 * 收到的邀请与本地可信管理员名单。断线或切换服务器时由服务层清空。
 */
final class SharedCoordinatesSession {
	static final long INVITE_TTL_MILLIS = 10 * 60_000L;
	static final long REQUEST_TTL_MILLIS = 10 * 60_000L;
	static final long TRUST_TTL_MILLIS = 60 * 60_000L;

	private record PendingInvite(String target, long expiresAt) {
	}

	private record ReceivedInvite(String admin, String x, String y, String z, String dimension, long expiresAt) {
	}

	private static final Map<String, PendingInvite> PENDING_INVITES = new HashMap<>();
	private static final Map<String, Long> PENDING_REQUESTS = new HashMap<>();
	private static final Map<String, ReceivedInvite> RECEIVED_INVITES = new HashMap<>();
	private static final Map<String, Long> TRUSTED_ADMINS = new HashMap<>();
	private static final Map<String, Long> INTEGRATED_ADMINS = new HashMap<>();

	private SharedCoordinatesSession() {
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	static synchronized void addPendingInvite(String target, long now) {
		PENDING_INVITES.put(key(target), new PendingInvite(target, now + INVITE_TTL_MILLIS));
	}

	static synchronized boolean hasPendingInvite(String target, long now) {
		String key = key(target);
		PendingInvite invite = PENDING_INVITES.get(key);
		if (invite == null) {
			return false;
		}
		if (invite.expiresAt() <= now) {
			PENDING_INVITES.remove(key);
			return false;
		}
		return true;
	}

	static synchronized boolean consumePendingInvite(String target, long now) {
		String key = key(target);
		PendingInvite invite = PENDING_INVITES.remove(key);
		return invite != null && invite.expiresAt() > now;
	}

	static synchronized void addPendingRequest(String admin, long now) {
		PENDING_REQUESTS.put(key(admin), now + REQUEST_TTL_MILLIS);
	}

	static synchronized boolean consumePendingRequest(String admin, long now) {
		Long expiresAt = PENDING_REQUESTS.remove(key(admin));
		return expiresAt != null && expiresAt > now;
	}

	static synchronized void rememberReceivedInvite(String admin, double x, double y, double z,
			String dimension, long now) {
		RECEIVED_INVITES.put(key(admin), new ReceivedInvite(admin,
			SharedCoordinatesProtocol.formatCoordinate(x),
			SharedCoordinatesProtocol.formatCoordinate(y),
			SharedCoordinatesProtocol.formatCoordinate(z),
			dimension, now + INVITE_TTL_MILLIS));
	}

	static synchronized boolean consumeReceivedInvite(String admin, double x, double y, double z,
			String dimension, long now) {
		String key = key(admin);
		ReceivedInvite invite = RECEIVED_INVITES.get(key);
		if (invite == null || invite.expiresAt() <= now) {
			RECEIVED_INVITES.remove(key);
			return false;
		}
		boolean matches = invite.x().equals(SharedCoordinatesProtocol.formatCoordinate(x))
			&& invite.y().equals(SharedCoordinatesProtocol.formatCoordinate(y))
			&& invite.z().equals(SharedCoordinatesProtocol.formatCoordinate(z))
			&& invite.dimension().equals(dimension);
		if (!matches) {
			return false;
		}
		RECEIVED_INVITES.remove(key);
		return true;
	}

	static synchronized boolean consumeReceivedInvite(String admin, long now) {
		String key = key(admin);
		ReceivedInvite invite = RECEIVED_INVITES.remove(key);
		return invite != null && invite.expiresAt() > now;
	}

	static synchronized void trustAdmin(String admin, long now) {
		TRUSTED_ADMINS.put(key(admin), now + TRUST_TTL_MILLIS);
	}

	// 集成服务端管理员名单按当前在线管理员整体替换，既续期也移除已离场/降权的管理员。
	static synchronized void replaceIntegratedAdmins(Collection<String> admins, long now) {
		INTEGRATED_ADMINS.clear();
		if (admins == null) {
			return;
		}
		long expiresAt = now + TRUST_TTL_MILLIS;
		for (String admin : admins) {
			if (admin != null && !admin.isEmpty()) {
				INTEGRATED_ADMINS.put(key(admin), expiresAt);
			}
		}
	}

	static synchronized boolean isTrustedAdmin(String admin, long now) {
		String key = key(admin);
		return isUnexpired(TRUSTED_ADMINS, key, now) || isUnexpired(INTEGRATED_ADMINS, key, now);
	}

	private static boolean isUnexpired(Map<String, Long> admins, String key, long now) {
		Long expiresAt = admins.get(key);
		if (expiresAt == null) {
			return false;
		}
		if (expiresAt <= now) {
			admins.remove(key);
			return false;
		}
		return true;
	}

	static synchronized void clear() {
		PENDING_INVITES.clear();
		PENDING_REQUESTS.clear();
		RECEIVED_INVITES.clear();
		TRUSTED_ADMINS.clear();
		INTEGRATED_ADMINS.clear();
	}
}
