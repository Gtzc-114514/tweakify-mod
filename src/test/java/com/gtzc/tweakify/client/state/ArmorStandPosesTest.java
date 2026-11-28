package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.Rotations;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.decoration.ArmorStand.ArmorStandPose;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 盔甲架姿态预设：基岩版官方角度、按配置筛选、未知代码忽略、循环与回绕。
 */
class ArmorStandPosesTest {
	// 姿态常量依赖实体类的静态初始化，先按其它测试的做法引导一次。
	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void defaultPresetsResolveInBuiltInOrder() {
		List<ArmorStandPose> poses = ArmorStandPoses.resolve(TweakifyModConfig.defaultArmorStandPosePresets());

		assertEquals(TweakifyModConfig.SUPPORTED_ARMOR_STAND_POSE_PRESETS.size(), poses.size());
		// 基岩版 default_pose：手臂略向外、双腿轻微外八，而不是全零站立。
		assertEquals(pose(r(0, 0, 0), r(0, 0, 0), r(-10, 0, -10), r(-15, 0, 10),
			r(-1, 0, -1), r(1, 0, 1)), poses.get(0));
		assertEquals(pose(r(-4, 67, 0), r(0, 8, 0), r(16, 32, -8), r(-99, 63, 0),
			r(0, -75, -8), r(4, 63, 8)), poses.get(poses.size() - 1), "最后一个预设是 hero_pose");
	}

	// 官方动画里的 "-this ± X" 直接作为绝对角度：抽查三个含 Y/Z 分量的姿势。
	@Test
	void officialBedrockAnglesArePreserved() {
		assertEquals(pose(r(15, 0, 0), r(0, 0, 2), r(-30, 15, 15), r(-60, -20, -10),
			r(-1, 0, -1), r(1, 0, 1)), ArmorStandPoses.resolve(List.of("solemn")).get(0));
		assertEquals(pose(r(-10, 0, -5), r(0, 0, 0), r(-105, 0, 0), r(-100, 0, 0),
			r(7, 0, 0), r(-46, 0, 0)), ArmorStandPoses.resolve(List.of("zombie")).get(0));
		assertEquals(pose(r(-5, 18, 0), r(0, 22, 0), r(8, 0, -114), r(0, 84, 111),
			r(-111, 55, 0), r(0, 23, -13)), ArmorStandPoses.resolve(List.of("cancan_a")).get(0));
	}

	@Test
	void configuredOrderFollowsBuiltInTable() {
		List<ArmorStandPose> forward = ArmorStandPoses.resolve(
			List.of(TweakifyModConfig.ARMOR_STAND_POSE_DEFAULT, TweakifyModConfig.ARMOR_STAND_POSE_SALUTE));
		List<ArmorStandPose> reversed = ArmorStandPoses.resolve(
			List.of(TweakifyModConfig.ARMOR_STAND_POSE_SALUTE, TweakifyModConfig.ARMOR_STAND_POSE_DEFAULT));

		assertEquals(2, forward.size());
		assertEquals(forward, reversed, "循环顺序固定按内置表，避免列表顺序影响红石结果");
	}

	@Test
	void unknownAndBlankCodesAreIgnored() {
		List<ArmorStandPose> poses = ArmorStandPoses.resolve(
			List.of("not_a_pose", "  ", TweakifyModConfig.ARMOR_STAND_POSE_ZOMBIE));

		assertEquals(1, poses.size());
	}

	// 旧坐姿在迁移阶段被移除（基岩版没有对应姿势），解析层不再支持。
	@Test
	void legacySittingCodeIsNoLongerSupported() {
		assertTrue(ArmorStandPoses.resolve(List.of("sitting")).isEmpty());
	}

	@Test
	void namespacedCodesAreAccepted() {
		// 旧版本可能把代码误写成命名空间形式，解析要能自愈。
		List<ArmorStandPose> poses = ArmorStandPoses.resolve(List.of("minecraft:salute"));

		assertEquals(1, poses.size());
	}

	@Test
	void emptyListDisablesCycling() {
		assertTrue(ArmorStandPoses.resolve(List.of()).isEmpty());
		assertTrue(ArmorStandPoses.resolve(null).isEmpty());
	}

	@Test
	void nextWrapsAroundTheConfiguredList() {
		List<ArmorStandPose> poses = ArmorStandPoses.resolve(
			List.of(TweakifyModConfig.ARMOR_STAND_POSE_DEFAULT, TweakifyModConfig.ARMOR_STAND_POSE_HONOR));
		ArmorStandPose first = poses.get(0);
		ArmorStandPose second = poses.get(1);

		assertEquals(second, ArmorStandPoses.next(poses, first));
		assertEquals(first, ArmorStandPoses.next(poses, second), "走到末尾后回到第一个");
	}

	@Test
	void unknownCurrentPoseStartsFromFirstPreset() {
		List<ArmorStandPose> poses = ArmorStandPoses.resolve(
			List.of(TweakifyModConfig.ARMOR_STAND_POSE_NO_POSE));
		ArmorStandPose other = ArmorStandPoses.resolve(
			List.of(TweakifyModConfig.ARMOR_STAND_POSE_ZOMBIE)).get(0);

		assertNotEquals(poses.get(0), other);
		assertEquals(poses.get(0), ArmorStandPoses.next(poses, other));
	}

	private static Rotations r(float x, float y, float z) {
		return new Rotations(x, y, z);
	}

	private static ArmorStandPose pose(Rotations head, Rotations body, Rotations leftArm, Rotations rightArm,
			Rotations leftLeg, Rotations rightLeg) {
		return new ArmorStandPose(head, body, leftArm, rightArm, leftLeg, rightLeg);
	}
}
