package com.gtzc.tweakify.client.state;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * 潜行右键陶罐取物：蹲下右键装有物品的陶罐时每次取出一个物品。
 *
 * <p>交互判定由 {@code ServerPlayerGameMode.useItemOn} 头部入口调用（客户端在
 * {@code MultiPlayerGameMode.performUseItemOn} 做预测），因此仅在单人/局域网
 * （模组同时作用于集成服务端）时生效。返回 null 表示放行原版交互
 * （空陶罐、未潜行或权限不足时仍按原版处理）。
 */
public final class DecoratedPotTakeRules {
	private DecoratedPotTakeRules() {
	}

	// 纯判定：只有潜行且陶罐里确实有物品时才接管交互。
	public static boolean shouldTake(boolean clientSide, boolean sneaking, boolean hasItem) {
		return !clientSide && sneaking && hasItem;
	}

	// 服务端入口：返回 null 表示放行原版交互。
	public static InteractionResult onUseItemOn(BlockState state, Level level, BlockPos pos, Player player) {
		if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
			return null;
		}
		if (player.isSpectator() || !(level.getBlockEntity(pos) instanceof DecoratedPotBlockEntity pot)) {
			return null;
		}
		ItemStack stored = pot.getTheItem();
		if (!shouldTake(level.isClientSide(), player.isCrouching(), !stored.isEmpty())) {
			return null;
		}
		// 复刻原版交互的前置守卫：特性开关禁用的方块或没有交互权限时交还原版处理。
		if (!state.getBlock().isEnabled(level.enabledFeatures())
			|| !level.mayInteract(player, pos)
			|| player.blockActionRestricted(level, pos, player.gameMode())) {
			return null;
		}

		ItemStack taken = pot.splitTheItem(1);
		if (taken.isEmpty()) {
			return null;
		}
		pot.setChanged();
		serverLevel.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.BLOCKS, 1.0F, 0.8F);
		level.gameEvent(serverPlayer, GameEvent.BLOCK_CHANGE, pos);
		if (!player.addItem(taken)) {
			Block.popResource(level, pos, taken);
		}
		return InteractionResult.SUCCESS;
	}
}
