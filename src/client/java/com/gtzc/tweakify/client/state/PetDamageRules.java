package com.gtzc.tweakify.client.state;

/**
 * 关闭宠物伤害的纯规则：混入只负责收集“是否已有主人 / 伤害是否来自主人”，
 * 判定集中在这里，方便不启动客户端做单元测试。
 *
 * <p>“已驯服宠物”与“己方坐骑”在混入侧统一折算为“有主人”，二者共用同一套规则。
 */
public final class PetDamageRules {
	private PetDamageRules() {
	}

	/**
	 * @param enabled   总开关是否开启
	 * @param ownerOnly 是否只免疫主人的伤害
	 * @param owned     受伤实体是否已有主人（驯服宠物或己方坐骑）
	 * @param fromOwner 伤害来源是否是该实体的主人
	 * @return true 表示取消这次伤害
	 */
	public static boolean shouldBlock(boolean enabled, boolean ownerOnly, boolean owned, boolean fromOwner) {
		if (!enabled || !owned) {
			return false;
		}
		return !ownerOnly || fromOwner;
	}
}
