package com.gtzc.tweakify.client.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 暴露方块的受保护随机刻方法，供骨粉催熟紫颂时复用原版生长逻辑。
 *
 * <p>紫颂花只能通过随机刻继续生长；这里直接调用方块自身的 {@code randomTick}，
 * 不复制原版生长算法，避免版本升级后行为漂移。
 */
@Mixin(BlockBehaviour.class)
public interface BlockBehaviourRandomTickAccess {
	@Invoker("randomTick")
	void tweakify$randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random);
}
