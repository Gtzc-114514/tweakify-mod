package com.gtzc.tweakify.client.state;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/**
 * 卸载实体（参考 Dismount Entity）：潜行右键有乘客的船/矿车时，让上面的生物下车。
 *
 * <p>纯判定只负责开关、潜行、载具种类与玩家豁免；真正让乘客下车在
 * {@code PlayerDismountEntityMixin}，下车动作只在服务端执行。
 *
 * <p>载具上有玩家时默认整辆跳过（子项「卸下玩家」可放开），
 * 避免把其他玩家从其载具上拽下来。
 */
public final class DismountEntityRules {
	private DismountEntityRules() {
	}

	// 只处理船与矿车：其它载具（猪、骆驼、马等）保持原版交互。
	public static boolean isSupportedVehicle(Entity vehicle) {
		return vehicle instanceof AbstractBoat || vehicle instanceof AbstractMinecart;
	}

	// 载具上是否有玩家乘客。
	public static boolean hasPlayerPassenger(Entity vehicle) {
		for (Entity passenger : vehicle.getPassengers()) {
			if (passenger instanceof Player) {
				return true;
			}
		}
		return false;
	}

	// 是否应卸载：开关、潜行、载具种类、有乘客，以及玩家豁免。
	public static boolean shouldDismount(boolean enabled, boolean sneaking, boolean supportedVehicle,
										 boolean hasPassenger, boolean playerPassenger,
										 boolean dismountPlayers) {
		if (!enabled || !sneaking || !supportedVehicle || !hasPassenger) {
			return false;
		}
		// 默认有玩家乘客时整辆跳过；开启「卸下玩家」后连玩家一起卸下。
		return dismountPlayers || !playerPassenger;
	}

	// 便捷入口：直接从实体上读取载具种类与乘客信息。
	public static boolean shouldDismount(boolean enabled, boolean sneaking, Entity vehicle,
										 boolean dismountPlayers) {
		return shouldDismount(enabled, sneaking, isSupportedVehicle(vehicle),
			!vehicle.getPassengers().isEmpty(), hasPlayerPassenger(vehicle), dismountPlayers);
	}
}
