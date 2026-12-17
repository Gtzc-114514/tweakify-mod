package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.DecoratedPotTakeRules;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 潜行右键陶罐取物：服务端在 {@code ServerPlayerGameMode.useItemOn} 头部接管潜行右键，
 * 每次从陶罐里取出一个物品交给玩家；未潜行、空陶罐或非陶罐情况原样放行。
 *
 * <p>原版在潜行且任一手持物品时会直接跳过 {@code BlockState.useItemOn}，因此拦截点必须
 * 前移到游戏模式入口，否则手持物品时功能不会触发。仅单人/局域网（模组同时作用于集成服务端）
 * 生效；钩子是否注入成功看日志 "Mixin hook active: decoratedPotTakeItem"。
 */
@Mixin(ServerPlayerGameMode.class)
public class DecoratedPotTakeMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$DECORATED_POT_TAKE_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$DECORATED_POT_SYNC_PROBE = new AtomicBoolean();

	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$takeItemOnSneak(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
			BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		HookProbe.markOnce(TWEAKIFY$DECORATED_POT_TAKE_PROBE, "decoratedPotTakeItem");
		if (!TweakifyMod.config().functions.decoratedPotTakeItem || level.isClientSide()
			|| player == null || hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof DecoratedPotBlock)) {
			return;
		}
		InteractionResult result = DecoratedPotTakeRules.onUseItemOn(state, level, pos, player);
		if (result != null) {
			cir.setReturnValue(result);
		}
	}

	// 原版放入物品不调用 sendBlockUpdated，主动同步陶罐方块实体，保证客户端预测能读到最后放入的物品。
	@Inject(method = "useItemOn", at = @At("RETURN"), require = 0)
	private void tweakify$syncDecoratedPotAfterUse(ServerPlayer player, Level level, ItemStack stack,
			InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		HookProbe.markOnce(TWEAKIFY$DECORATED_POT_SYNC_PROBE, "decoratedPotSync");
		if (!TweakifyMod.config().functions.decoratedPotTakeItem || level.isClientSide()
			|| hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof DecoratedPotBlock)
			|| !(level.getBlockEntity(pos) instanceof DecoratedPotBlockEntity)) {
			return;
		}
		InteractionResult result = cir.getReturnValue();
		if (result == null || !result.consumesAction()) {
			return;
		}
		level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
	}
}
