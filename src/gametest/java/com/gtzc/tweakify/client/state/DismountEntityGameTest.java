package com.gtzc.tweakify.client.state;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * 卸载实体的服务端 GameTest：真实 ServerLevel 上的船/矿车、真实乘客与玩家豁免。
 *
 * <p>GameTest 运行在专用服务端（{@code enableClientGameTests = false}），
 * 客户端 Mixin 不会加载，因此这里直接驱动 Mixin 委托的
 * {@link DismountEntityRules#tryDismount} 执行下车与跳过判定；
 * {@code Player.interactOn} 的注入点接线由 MixinInjectionTargetTest 静态校验，
 * 潜行/开关等参数组合由 DismountEntityRulesTest 覆盖。
 */
public class DismountEntityGameTest {
	// 载具放在结构内相对坐标 (3,1,3)，下方放石块当地板，避免实体悬空。
	private static final BlockPos VEHICLE_POS = new BlockPos(3, 1, 3);
	private static final BlockPos FLOOR_POS = VEHICLE_POS.below();

	@GameTest(maxTicks = 40)
	public void boatMobPassengerDismounts(GameTestHelper helper) {
		Boat boat = spawnBoat(helper);
		Cow cow = spawnCow(helper);
		helper.assertTrue(cow.startRiding(boat), "cow should ride the boat");
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		boolean handled = DismountEntityRules.tryDismount(true, true, player, boat, false);

		helper.assertTrue(handled, "sneak right-click should take over the interaction");
		assertNoPassengers(helper, boat);
		helper.assertTrue(cow.getVehicle() == null, "cow should leave the boat");
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void minecartMobPassengerDismounts(GameTestHelper helper) {
		Minecart minecart = spawnMinecart(helper);
		Cow cow = spawnCow(helper);
		helper.assertTrue(cow.startRiding(minecart), "cow should ride the minecart");
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		boolean handled = DismountEntityRules.tryDismount(true, true, player, minecart, false);

		helper.assertTrue(handled, "sneak right-click should take over the interaction");
		assertNoPassengers(helper, minecart);
		helper.assertTrue(cow.getVehicle() == null, "cow should leave the minecart");
		helper.succeed();
	}

	// 有玩家乘客的载具整辆跳过：生物与其他玩家都不能被拽下车。
	@GameTest(maxTicks = 40)
	public void vehicleWithPlayerPassengerIsSkipped(GameTestHelper helper) {
		Boat boat = spawnBoat(helper);
		Cow cow = spawnCow(helper);
		helper.assertTrue(cow.startRiding(boat), "cow should ride the boat");
		Player passenger = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.assertTrue(passenger.startRiding(boat), "mock player should ride the boat");
		Player rightClicker = helper.makeMockPlayer(GameType.SURVIVAL);

		boolean handled = DismountEntityRules.tryDismount(true, true, rightClicker, boat, false);

		helper.assertTrue(!handled, "a vehicle carrying a player must be skipped");
		helper.assertTrue(cow.getVehicle() == boat, "cow should stay in the boat");
		helper.assertTrue(passenger.getVehicle() == boat, "player passenger should stay in the boat");
		helper.succeed();
	}

	// 子项「卸下玩家」开启后，玩家乘客与其他生物一起下车。
	@GameTest(maxTicks = 40)
	public void playerPassengerDismountsWhenOptionEnabled(GameTestHelper helper) {
		Boat boat = spawnBoat(helper);
		Cow cow = spawnCow(helper);
		helper.assertTrue(cow.startRiding(boat), "cow should ride the boat");
		Player passenger = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.assertTrue(passenger.startRiding(boat), "mock player should ride the boat");
		Player rightClicker = helper.makeMockPlayer(GameType.SURVIVAL);

		boolean handled = DismountEntityRules.tryDismount(true, true, rightClicker, boat, true);

		helper.assertTrue(handled, "dismounting players should take over the interaction");
		assertNoPassengers(helper, boat);
		helper.assertTrue(cow.getVehicle() == null, "cow should leave the boat");
		helper.assertTrue(passenger.getVehicle() == null, "player passenger should leave the boat");
		helper.succeed();
	}

	// 未潜行时保持原版交互：不接管、乘客留在车上。
	@GameTest(maxTicks = 40)
	public void noDismountWithoutSneak(GameTestHelper helper) {
		Boat boat = spawnBoat(helper);
		Cow cow = spawnCow(helper);
		helper.assertTrue(cow.startRiding(boat), "cow should ride the boat");
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		boolean handled = DismountEntityRules.tryDismount(true, false, player, boat, false);

		helper.assertTrue(!handled, "right-click without sneaking must fall through to vanilla");
		helper.assertTrue(cow.getVehicle() == boat, "cow should stay in the boat");
		helper.succeed();
	}

	private static Boat spawnBoat(GameTestHelper helper) {
		helper.setBlock(FLOOR_POS, Blocks.STONE);
		return helper.spawn(EntityTypes.OAK_BOAT, VEHICLE_POS);
	}

	private static Minecart spawnMinecart(GameTestHelper helper) {
		helper.setBlock(FLOOR_POS, Blocks.STONE);
		return helper.spawn(EntityTypes.MINECART, VEHICLE_POS);
	}

	private static Cow spawnCow(GameTestHelper helper) {
		return helper.spawn(EntityTypes.COW, VEHICLE_POS);
	}

	private static void assertNoPassengers(GameTestHelper helper, Entity vehicle) {
		helper.assertTrue(vehicle.getPassengers().isEmpty(),
			"vehicle should have no passengers left, actual=" + vehicle.getPassengers().size());
	}
}
