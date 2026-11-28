package com.gtzc.tweakify.client.state;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

import java.util.List;

/**
 * 卸载实体（参考 Dismount Entity）：潜行右键有乘客的船/矿车时，让上面的生物下车。
 *
 * <p>{@link #shouldDismount} 负责纯判定（开关、潜行、载具种类与玩家豁免）；
 * {@link #tryDismount} 在判定通过时执行下车，并按原版惯例只在服务端真正
 * 移除乘客——客户端只返回“已接管”供调用方提前返回成功，避免继续执行原版交互。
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

	// Mixin 入口：读取玩家当前潜行姿态后尝试卸载。
	public static boolean tryDismount(Player player, Entity vehicle, boolean dismountPlayers) {
		return tryDismount(true, player.isCrouching(), player, vehicle, dismountPlayers);
	}

	/**
	 * 尝试卸载：判定通过时接管本次交互并让乘客下车。
	 *
	 * <p>返回 true 表示调用方应提前返回成功（不再执行原版交互）；
	 * 客户端只返回 true，真正下车由服务端完成，两边各自独立判定。
	 *
	 * <p>潜行状态与开关参数显式传入，便于 GameTest 在服务端直接用真实
	 * 船/矿车验证下车与玩家豁免，而不依赖客户端按键与配置实例。
	 */
	public static boolean tryDismount(boolean enabled, boolean sneaking, Player player, Entity vehicle,
									  boolean dismountPlayers) {
		if (!shouldDismount(enabled, sneaking, vehicle, dismountPlayers)) {
			return false;
		}
		if (!player.level().isClientSide()) {
			// 复制一份再遍历：stopRiding 会原地修改乘客列表。
			for (Entity passenger : List.copyOf(vehicle.getPassengers())) {
				passenger.stopRiding();
			}
		}
		return true;
	}
}
