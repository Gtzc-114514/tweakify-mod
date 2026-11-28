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

	// 官方动画里的 "-this ± X" 直接作为绝对角度：13 个预设逐部位核对。
	@Test
	void officialBedrockAnglesArePreservedForEveryPreset() {
		assertOfficial("default", new float[][]{
			{0, 0, 0}, {0, 0, 0}, {-10, 0, -10}, {-15, 0, 10}, {-1, 0, -1}, {1, 0, 1}});
		assertOfficial("no_pose", new float[][]{
			{0, 0, 0}, {0, 0, 0}, {0, 0, 0}, {0, 0.01F, 0.01F}, {0, -0.1F, -0.01F}, {0, 0, 0}});
		assertOfficial("solemn", new float[][]{
			{15, 0, 0}, {0, 0, 2}, {-30, 15, 15}, {-60, -20, -10}, {-1, 0, -1}, {1, 0, 1}});
		assertOfficial("athena", new float[][]{
			{-5, 0, 0}, {0, 0, 2}, {10, 0, -5}, {-60, 20, -10}, {-3, -3, -3}, {3, 3, 3}});
		assertOfficial("brandish", new float[][]{
			{-15, 0, 0}, {0, 0, -2}, {20, 0, -10}, {-110, 50, 0}, {5, -3, -3}, {-5, 3, 3}});
		assertOfficial("honor", new float[][]{
			{-15, 0, 0}, {0, 0, 0}, {-110, 35, 0}, {-110, -35, 0}, {5, -3, -3}, {-5, 3, 3}});
		assertOfficial("entertain", new float[][]{
			{-15, 0, 0}, {0, 0, 0}, {-110, -35, 0}, {-110, 35, 0}, {5, -3, -3}, {-5, 3, 3}});
		assertOfficial("salute", new float[][]{
			{0, 0, 0}, {0, 0, 0}, {10, 0, -5}, {-70, -40, 0}, {-1, 0, -1}, {1, 0, 1}});
		assertOfficial("riposte", new float[][]{
			{16, 20, 0}, {0, 0, 0}, {4, 8, 237}, {246, 0, 89}, {-14, -18, -16}, {8, 20, 4}});
		assertOfficial("zombie", new float[][]{
			{-10, 0, -5}, {0, 0, 0}, {-105, 0, 0}, {-100, 0, 0}, {7, 0, 0}, {-46, 0, 0}});
		assertOfficial("cancan_a", new float[][]{
			{-5, 18, 0}, {0, 22, 0}, {8, 0, -114}, {0, 84, 111}, {-111, 55, 0}, {0, 23, -13}});
		assertOfficial("cancan_b", new float[][]{
			{-10, -20, 0}, {0, -18, 0}, {0, 0, -112}, {8, 90, 111}, {0, 0, 13}, {-119, -42, 0}});
		assertOfficial("hero", new float[][]{
			{-4, 67, 0}, {0, 8, 0}, {16, 32, -8}, {-99, 63, 0}, {0, -75, -8}, {4, 63, 8}});
	}

	// 基岩版 default_pose 与 Java 原版默认姿态一致（手臂本就略向外）。
	@Test
	void defaultPoseMatchesVanillaDefault() {
		assertEquals(ArmorStandPose.DEFAULT, ArmorStandPoses.resolve(List.of("default")).get(0));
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

	private static void assertOfficial(String code, float[][] parts) {
		assertEquals(poseFrom(parts), ArmorStandPoses.resolve(List.of(code)).get(0), code);
	}

	private static ArmorStandPose poseFrom(float[][] parts) {
		return pose(r(parts[0]), r(parts[1]), r(parts[2]), r(parts[3]), r(parts[4]), r(parts[5]));
	}

	private static Rotations r(float[] v) {
		return new Rotations(v[0], v[1], v[2]);
	}

	private static ArmorStandPose pose(Rotations head, Rotations body, Rotations leftArm, Rotations rightArm,
			Rotations leftLeg, Rotations rightLeg) {
		return new ArmorStandPose(head, body, leftArm, rightArm, leftLeg, rightLeg);
	}
}
