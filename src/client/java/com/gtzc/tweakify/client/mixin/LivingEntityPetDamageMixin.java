package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.PetDamageRules;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 关闭宠物伤害：自己驯服的宠物与己方坐骑不再受伤。
 *
 * <p>判定使用 {@link OwnableEntity}，同时覆盖狼/猫/鹦鹉等驯服宠物与马、驴、骡、羊驼等
 * 可驯服坐骑。默认只免疫主人的伤害（含主人的弹射物），避免误伤；关闭子设置
 * 「仅免疫主人伤害」后，这些生物对所有伤害来源免疫。
 * 判定发生在服务端伤害入口，客户端只按服务端同步的结果渲染。
 */
@Mixin(LivingEntity.class)
public class LivingEntityPetDamageMixin {
	@Inject(method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$blockPetDamage(ServerLevel level, DamageSource source, float amount,
										 CallbackInfoReturnable<Boolean> cir) {
		HookProbe.markOnce("disablePetDamage");
		if (!((Object) this instanceof OwnableEntity ownable)) {
			return;
		}
		// 有主人即视为宠物/坐骑：驯服动物与马、驴、骡、羊驼都实现 OwnableEntity。
		LivingEntity owner = ownable.getOwner();
		if (owner == null) {
			return;
		}
		TweakifyModConfig config = TweakifyMod.config();
		Entity attacker = source.getEntity();
		if (PetDamageRules.shouldBlock(config.modified.disablePetDamage,
			config.modified.petDamageOwnerOnly, true, attacker == owner)) {
			cir.setReturnValue(false);
		}
	}
}
