package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.core.Rotations;
import net.minecraft.world.entity.decoration.ArmorStand.ArmorStandPose;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 盔甲架姿态预设（基岩版官方 13 姿势）：提供一组固定的 {@link ArmorStandPose} 与循环逻辑。
 *
 * <p>角度取自基岩版资源包的 {@code armor_stand.animation.json}（Mojang/bedrock-samples），
 * 动画里的 {@code -this ± X} 在这里直接使用 X，即与当前姿态无关的绝对角度。
 *
 * <p>预设按代码固定顺序循环；配置列表只决定「参与循环的集合」——
 * 实际顺序始终以本表为准，避免列表顺序变化导致红石脉冲的下一姿态不可预测。
 */
public final class ArmorStandPoses {
	// 必须在 PRESETS 之前初始化：buildPresets 在类初始化阶段引用它。
	private static final Rotations ZERO = new Rotations(0.0F, 0.0F, 0.0F);

	private static final Map<String, ArmorStandPose> PRESETS = buildPresets();

	private ArmorStandPoses() {
	}

	private static Map<String, ArmorStandPose> buildPresets() {
		Map<String, ArmorStandPose> presets = new LinkedHashMap<>();
		// 与基岩版 animation.armor_stand.*_pose 逐一对应；顺序与基岩版姿势列表一致。
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_DEFAULT, pose(
			ZERO, ZERO, rot(-10.0F, 0.0F, -10.0F), rot(-15.0F, 0.0F, 10.0F),
			 rot(-1.0F, 0.0F, -1.0F), rot(1.0F, 0.0F, 1.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_NO_POSE, pose(
			ZERO, ZERO, ZERO, rot(0.0F, 0.01F, 0.01F),
			 rot(0.0F, -0.1F, -0.01F), ZERO));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_SOLEMN, pose(
			rot(15.0F, 0.0F, 0.0F), rot(0.0F, 0.0F, 2.0F), rot(-30.0F, 15.0F, 15.0F),
			 rot(-60.0F, -20.0F, -10.0F), rot(-1.0F, 0.0F, -1.0F), rot(1.0F, 0.0F, 1.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_ATHENA, pose(
			rot(-5.0F, 0.0F, 0.0F), rot(0.0F, 0.0F, 2.0F), rot(10.0F, 0.0F, -5.0F),
			 rot(-60.0F, 20.0F, -10.0F), rot(-3.0F, -3.0F, -3.0F), rot(3.0F, 3.0F, 3.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_BRANDISH, pose(
			rot(-15.0F, 0.0F, 0.0F), rot(0.0F, 0.0F, -2.0F), rot(20.0F, 0.0F, -10.0F),
			 rot(-110.0F, 50.0F, 0.0F), rot(5.0F, -3.0F, -3.0F), rot(-5.0F, 3.0F, 3.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_HONOR, pose(
			rot(-15.0F, 0.0F, 0.0F), ZERO, rot(-110.0F, 35.0F, 0.0F), rot(-110.0F, -35.0F, 0.0F),
			 rot(5.0F, -3.0F, -3.0F), rot(-5.0F, 3.0F, 3.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_ENTERTAIN, pose(
			rot(-15.0F, 0.0F, 0.0F), ZERO, rot(-110.0F, -35.0F, 0.0F), rot(-110.0F, 35.0F, 0.0F),
			 rot(5.0F, -3.0F, -3.0F), rot(-5.0F, 3.0F, 3.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_SALUTE, pose(
			ZERO, ZERO, rot(10.0F, 0.0F, -5.0F), rot(-70.0F, -40.0F, 0.0F),
			 rot(-1.0F, 0.0F, -1.0F), rot(1.0F, 0.0F, 1.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_RIPOSTE, pose(
			rot(16.0F, 20.0F, 0.0F), ZERO, rot(4.0F, 8.0F, 237.0F), rot(246.0F, 0.0F, 89.0F),
			 rot(-14.0F, -18.0F, -16.0F), rot(8.0F, 20.0F, 4.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_ZOMBIE, pose(
			rot(-10.0F, 0.0F, -5.0F), ZERO, rot(-105.0F, 0.0F, 0.0F), rot(-100.0F, 0.0F, 0.0F),
			 rot(7.0F, 0.0F, 0.0F), rot(-46.0F, 0.0F, 0.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_CANCAN_A, pose(
			rot(-5.0F, 18.0F, 0.0F), rot(0.0F, 22.0F, 0.0F), rot(8.0F, 0.0F, -114.0F),
			 rot(0.0F, 84.0F, 111.0F), rot(-111.0F, 55.0F, 0.0F), rot(0.0F, 23.0F, -13.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_CANCAN_B, pose(
			rot(-10.0F, -20.0F, 0.0F), rot(0.0F, -18.0F, 0.0F), rot(0.0F, 0.0F, -112.0F),
			 rot(8.0F, 90.0F, 111.0F), rot(0.0F, 0.0F, 13.0F), rot(-119.0F, -42.0F, 0.0F)));
		presets.put(TweakifyModConfig.ARMOR_STAND_POSE_HERO, pose(
			rot(-4.0F, 67.0F, 0.0F), rot(0.0F, 8.0F, 0.0F), rot(16.0F, 32.0F, -8.0F),
			 rot(-99.0F, 63.0F, 0.0F), rot(0.0F, -75.0F, -8.0F), rot(4.0F, 63.0F, 8.0F)));
		return Collections.unmodifiableMap(presets);
	}

	private static Rotations rot(float x, float y, float z) {
		return new Rotations(x, y, z);
	}

	private static ArmorStandPose pose(Rotations head, Rotations body, Rotations leftArm, Rotations rightArm,
			Rotations leftLeg, Rotations rightLeg) {
		return new ArmorStandPose(head, body, leftArm, rightArm, leftLeg, rightLeg);
	}

	// 按配置列表解析出可用姿态：未知代码忽略，重复姿态只保留一次，顺序按本表。
	public static List<ArmorStandPose> resolve(List<String> codes) {
		List<ArmorStandPose> poses = new ArrayList<>();
		if (codes == null) {
			return poses;
		}
		for (Map.Entry<String, ArmorStandPose> entry : PRESETS.entrySet()) {
			if (!containsCode(codes, entry.getKey())) {
				continue;
			}
			if (!poses.contains(entry.getValue())) {
				poses.add(entry.getValue());
			}
		}
		return poses;
	}

	private static boolean containsCode(List<String> codes, String code) {
		for (String raw : codes) {
			if (raw == null) {
				continue;
			}
			String normalized = raw.trim().toLowerCase(Locale.ROOT);
			// 容忍被旧版本误写成命名空间形式的代码（minecraft:salute），让已污染的配置自愈。
			if (normalized.startsWith("minecraft:")) {
				normalized = normalized.substring("minecraft:".length());
			}
			if (normalized.equals(code)) {
				return true;
			}
		}
		return false;
	}

	// 循环到下一个预设：当前姿态不在列表里时从第一个开始。
	public static ArmorStandPose next(List<ArmorStandPose> presets, ArmorStandPose current) {
		if (presets.isEmpty()) {
			return current;
		}
		int index = presets.indexOf(current);
		return presets.get((index + 1) % presets.size());
	}
}
