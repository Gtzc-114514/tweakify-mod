package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 潜行右键陶罐取物（客户端预测）：与 {@code DecoratedPotTakeMixin} 的服务端拦截保持一致，
 * 潜行且指向陶罐时预测为成功交互，避免客户端按手持物品先执行预测放置/使用。
 * 仅在集成服务端（单人/局域网主机）生效，与服务端取物功能的作用域一致；
 * 服务端在放入物品后会同步方块实体内容，客户端据此判断陶罐是否确实装有物品。
 */
@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeDecoratedPotMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$DECORATED_POT_TAKE_CLIENT_PROBE = new AtomicBoolean();

	@Inject(method = "performUseItemOn", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$predictTakeItem(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
			CallbackInfoReturnable<InteractionResult> cir) {
		HookProbe.markOnce(TWEAKIFY$DECORATED_POT_TAKE_CLIENT_PROBE, "decoratedPotTakeClient");
		if (!TweakifyMod.config().functions.decoratedPotTakeItem || player == null || hit == null
			|| hit.getType() != HitResult.Type.BLOCK || !player.isCrouching() || player.isSpectator()
			|| Minecraft.getInstance().getSingleplayerServer() == null) {
			return;
		}
		BlockPos pos = hit.getBlockPos();
		if (!(player.level().getBlockState(pos).getBlock() instanceof DecoratedPotBlock)
			|| !(player.level().getBlockEntity(pos) instanceof DecoratedPotBlockEntity pot)
			|| pot.getTheItem().isEmpty()) {
			return;
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}
