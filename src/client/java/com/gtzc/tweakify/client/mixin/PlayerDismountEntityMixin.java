package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.DismountEntityRules;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 卸载实体（参考 Dismount Entity）：潜行右键有乘客的船/矿车时，让上面的生物下车。
 *
 * <p>客户端与集成服务端都会走 {@link Player#interactOn}：两端都提前返回成功，
 * 避免客户端继续执行原版交互（例如打开箱子矿车的界面）；
 * 真正让乘客下车只在服务端执行，乘客列表由原版同步到客户端。
 */
@Mixin(Player.class)
public abstract class PlayerDismountEntityMixin {
	@Inject(method = "interactOn", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$dismountEntity(Entity target, InteractionHand hand, Vec3 hitVec,
										 CallbackInfoReturnable<InteractionResult> cir) {
		HookProbe.markOnce("dismountEntity");
		TweakifyModConfig config = TweakifyMod.config();
		Player player = (Player) (Object) this;
		if (!DismountEntityRules.shouldDismount(config.functions.dismountEntity,
			player.isCrouching(), target, config.functions.dismountEntityPlayers)) {
			return;
		}
		if (!player.level().isClientSide()) {
			// 复制一份再遍历：stopRiding 会原地修改乘客列表。
			for (Entity passenger : List.copyOf(target.getPassengers())) {
				passenger.stopRiding();
			}
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}
