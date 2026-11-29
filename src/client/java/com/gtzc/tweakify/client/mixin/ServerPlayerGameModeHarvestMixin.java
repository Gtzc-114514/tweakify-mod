package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.RightClickHarvestRules;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 右键收割：服务端 useItemOn 前接管成熟作物与甘蔗/仙人掌的右键交互。
 *
 * <p>规则类返回 null 时原样调用原版方法；返回结果时短路，原版交互不会执行。
 * 交互判定发生在服务端，因此仅在单人/局域网（模组同时作用于集成服务端）时生效。
 * 钩子是否注入成功看日志 "Mixin hook active: rightClickHarvest"。
 */
@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerGameModeHarvestMixin {
	// useItemOn 每次右键方块都会走到，用 AtomicBoolean 探针避免热路径上的集合哈希。
	@Unique
	private static final AtomicBoolean TWEAKIFY$HARVEST_PROBE = new AtomicBoolean();

	@WrapMethod(method = "useItemOn", require = 0)
	private InteractionResult tweakify$rightClickHarvest(ServerPlayer player, Level world, ItemStack stack,
			InteractionHand hand, BlockHitResult hitResult, Operation<InteractionResult> original) {
		HookProbe.markOnce(TWEAKIFY$HARVEST_PROBE, "rightClickHarvest");
		if (world instanceof ServerLevel serverLevel) {
			TweakifyModConfig config = TweakifyMod.config();
			if (config.functions.rightClickHarvest) {
				InteractionResult result = RightClickHarvestRules.onUseBlock(
					player, serverLevel, stack, hand, hitResult);
				if (result != null) {
					return result;
				}
			}
		}
		return original.call(player, world, stack, hand, hitResult);
	}
}
