package com.gtzc.tweakify.client.mixin;

import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 读取作物年龄属性：补种时把年龄属性重置为 0，
 * 而不是用 getStateForAge 重建状态（会丢掉模组作物上的额外属性）。
 */
@Mixin(CropBlock.class)
public interface CropBlockAccessor {
	@Invoker("getAgeProperty")
	IntegerProperty tweakify$getAgeProperty();
}
