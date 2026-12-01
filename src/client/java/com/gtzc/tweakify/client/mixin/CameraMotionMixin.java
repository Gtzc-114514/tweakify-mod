package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.CameraMotion;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 把 {@link CameraMotion} 计算出的角度偏移叠加到相机的渲染状态上。
 *
 * <p>只修改 {@code CameraRenderState} 的 xRot/yRot、orientation 与
 * viewRotationMatrix，不改 Camera 的实际视角；因此鼠标视角、碰撞与准星
 * 判定保持原版，第一/第三人称可以分别开关。
 */
@Mixin(Camera.class)
public class CameraMotionMixin {
	@Unique
	private final CameraMotion.State tweakify$cameraMotion = new CameraMotion.State();
	// 每帧复用的旋转/逆矩阵缓冲：相机运动开启时避免每帧新建 4 个 JOML 对象。
	@Unique
	private final Quaternionf tweakify$deltaRotation = new Quaternionf();
	@Unique
	private final Quaternionf tweakify$inverseRotation = new Quaternionf();
	@Unique
	private final Matrix4f tweakify$inverseMatrix = new Matrix4f();
	// 设置项记录按 9 个布尔开关 + 强度缓存：配置不变时不重建。
	@Unique
	private CameraMotion.Settings tweakify$cachedSettings;
	@Unique
	private long tweakify$cachedSettingsKey;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void tweakify$applyCameraMotion(CameraRenderState state, DeltaTracker deltaTracker,
			CallbackInfo callback) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		TweakifyModConfig config = TweakifyMod.config();
		if (!config.functions.cameraMotion || player == null
				|| state.isPanoramicMode) {
			tweakify$cameraMotion.reset();
			return;
		}

		Entity vehicle = player.getVehicle();
		Entity controlled = vehicle != null ? vehicle : player;
		Vec3 velocity = controlled.getDeltaMovement();
		double cameraX = state.pos == null ? 0.0 : state.pos.x;
		double cameraY = state.pos == null ? 0.0 : state.pos.y;
		double cameraZ = state.pos == null ? 0.0 : state.pos.z;
		double deltaSeconds = deltaTracker.getRealtimeDeltaTicks() / 20.0;
		CameraMotion.Input input = new CameraMotion.Input(
			state.xRot, state.yRot,
			velocity.x, velocity.y, velocity.z,
			state.isFirstPerson,
			player.isSwimming(),
			player.isFallFlying(),
			player.isSprinting(),
			vehicle != null,
			vehicle instanceof Animal,
			vehicle instanceof VehicleEntity,
			state.isPanoramicMode,
			CameraMotion.nowSeconds(),
			deltaSeconds,
			cameraX, cameraY, cameraZ);
		CameraMotion.Offset offset = tweakify$cameraMotion.update(
			input, this.tweakify$settingsFor(config));
		if (offset.isZero()) {
			return;
		}
		tweakify$applyOffset(state, offset);
	}

	// 设置项缓存：缓存键由 Settings.cacheKey 统一维护，与 fromConfig 的字段清单同处一处。
	@Unique
	private CameraMotion.Settings tweakify$settingsFor(TweakifyModConfig config) {
		long key = CameraMotion.Settings.cacheKey(config);
		CameraMotion.Settings cached = this.tweakify$cachedSettings;
		if (cached != null && key == this.tweakify$cachedSettingsKey) {
			return cached;
		}
		CameraMotion.Settings settings = CameraMotion.Settings.fromConfig(config);
		this.tweakify$cachedSettings = settings;
		this.tweakify$cachedSettingsKey = key;
		return settings;
	}

	// 把三个轴的角度偏移合成一个局部旋转：orientation *= Rx * Ry * Rz，
	// 视图矩阵左乘它的逆，保证渲染朝向与相机朝向严格一致。
	@Unique
	private void tweakify$applyOffset(CameraRenderState state, CameraMotion.Offset offset) {
		if (state.orientation == null || state.viewRotationMatrix == null) {
			return;
		}
		state.xRot += offset.pitch();
		state.yRot += offset.yaw();

		Quaternionf delta = this.tweakify$deltaRotation.identity();
		if (offset.pitch() != 0.0f) {
			delta.rotateX(offset.pitch() * Mth.DEG_TO_RAD);
		}
		if (offset.yaw() != 0.0f) {
			delta.rotateY(offset.yaw() * Mth.DEG_TO_RAD);
		}
		if (offset.roll() != 0.0f) {
			delta.rotateZ(offset.roll() * Mth.DEG_TO_RAD);
		}
		state.orientation.mul(delta);

		Quaternionf inverseRotation = this.tweakify$inverseRotation.set(delta).conjugate();
		this.tweakify$inverseMatrix.identity().rotation(inverseRotation);
		state.viewRotationMatrix.mulLocal(this.tweakify$inverseMatrix);
	}
}
