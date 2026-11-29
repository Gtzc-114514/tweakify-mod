package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.mixin.CropBlockAccessor;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 右键收割：对着成熟作物右键直接收获并补种，甘蔗/仙人掌收获顶部一节。
 *
 * <p>交互判定发生在服务端，因此仅在单人/局域网（模组同时作用于集成服务端）时生效。
 * 收获时从原版掉落里扣除一份补种物再补种，避免复制种子；手持锄头参与收割时消耗 1 点耐久，
 * 并按锄头等级对周围成熟作物做范围收割。返回 null 表示放行原版交互。
 */
public final class RightClickHarvestRules {
	// 单格收获的基础饥饿消耗，与一次普通破坏方块一致（数值对齐原版交互实现）。
	private static final float BASE_EXHAUSTION = 0.008F;

	// 范围形状：单格 / 十字（铁、铜锄）/ 3x3（金、钻石锄）/ 菱形（下界合金锄）。
	enum RadiusShape {
		NONE,
		CROSS,
		SQUARE,
		DIAMOND
	}

	private RightClickHarvestRules() {
	}

	// 纯判定：作物年龄是否成熟。
	static boolean isMatureAge(int age, int maxAge) {
		return age >= maxAge;
	}

	// 纯判定：收获一格的饥饿消耗。
	static float harvestExhaustion(String hungerLevel) {
		return BASE_EXHAUSTION * TweakifyModConfig.harvestHungerModifier(hungerLevel);
	}

	// 纯判定：需要锄头时才拦截；可可豆永远不需要锄头。
	static boolean requiresHoe(boolean requireHoe, boolean cocoa) {
		return requireHoe && !cocoa;
	}

	// 纯判定：锄头等级对应的范围形状；未识别或非锄头为单格。
	static RadiusShape shapeOf(boolean radiusEnabled, ItemStack stack) {
		if (!radiusEnabled || !isHoe(stack)) {
			return RadiusShape.NONE;
		}
		Item item = stack.getItem();
		if (item == Items.NETHERITE_HOE) {
			return RadiusShape.DIAMOND;
		}
		if (item == Items.GOLDEN_HOE || item == Items.DIAMOND_HOE) {
			return RadiusShape.SQUARE;
		}
		if (item == Items.COPPER_HOE || item == Items.IRON_HOE) {
			return RadiusShape.CROSS;
		}
		return RadiusShape.NONE;
	}

	// 纯逻辑：范围收割的偏移表（不含中心）；十字只取四条正交方向。
	// 形状固定，偏移表在类加载时预计算一次，热路径只返回不可变列表。
	private static final List<BlockPos> CROSS_OFFSETS = buildOffsets(RadiusShape.CROSS);
	private static final List<BlockPos> SQUARE_OFFSETS = buildOffsets(RadiusShape.SQUARE);
	private static final List<BlockPos> DIAMOND_OFFSETS = buildOffsets(RadiusShape.DIAMOND);

	static List<BlockPos> radiusOffsets(RadiusShape shape) {
		return switch (shape) {
			case CROSS -> CROSS_OFFSETS;
			case SQUARE -> SQUARE_OFFSETS;
			case DIAMOND -> DIAMOND_OFFSETS;
			case NONE -> List.of();
		};
	}

	private static List<BlockPos> buildOffsets(RadiusShape shape) {
		int radius = switch (shape) {
			case SQUARE, CROSS -> 1;
			case DIAMOND -> 2;
			case NONE -> 0;
		};
		List<BlockPos> offsets = new ArrayList<>();
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (x == 0 && z == 0) {
					continue;
				}
				if (shape == RadiusShape.CROSS && x != 0 && z != 0) {
					continue;
				}
				if (shape == RadiusShape.DIAMOND && Math.abs(x) + Math.abs(z) > radius) {
					continue;
				}
				offsets.add(new BlockPos(x, 0, z));
			}
		}
		return List.copyOf(offsets);
	}

	// 只处理可收割方块：对石头、泥土等普通右键直接放行，避免无谓的权限与配置检查。
	private static boolean isHarvestTarget(BlockState state) {
		Block block = state.getBlock();
		return block instanceof CropBlock || block instanceof CocoaBlock
			|| block instanceof NetherWartBlock || block instanceof SugarCaneBlock
			|| block instanceof CactusBlock;
	}

	// 服务端入口：返回 null 表示放行原版交互。
	public static InteractionResult onUseBlock(ServerPlayer player, ServerLevel level, ItemStack stack,
			InteractionHand hand, BlockHitResult hit) {
		if (player.isSpectator() || player.isCrouching() || hand != InteractionHand.MAIN_HAND) {
			return null;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!isHarvestTarget(state)) {
			return null;
		}
		FunctionConfig functions = TweakifyMod.config().functions;
		boolean hoeInUse = isHoe(stack);
		boolean cocoa = state.getBlock() instanceof CocoaBlock;

		// 复刻原版 useItemOn 的前置守卫：特性开关禁用的方块直接失败；
		// 命中物品冷却时原版返回 PASS，两者都交还原版处理。
		if (!state.getBlock().isEnabled(level.enabledFeatures())
			|| player.getCooldowns().isOnCooldown(stack)) {
			return null;
		}
		// 收割同时执行破坏与放置：冒险模式没有对应方块权限时放行原版。
		if (player.blockActionRestricted(level, pos, player.gameMode())) {
			return null;
		}
		// 饥饿门槛：与原版一致，挨饿时不做任何收获。
		if (!TweakifyModConfig.HARVEST_HUNGER_NONE.equals(functions.rightClickHarvestHungerLevel)
			&& !player.getAbilities().instabuild && player.getFoodData().getFoodLevel() <= 0) {
			return null;
		}
		// 经验消耗门槛：等级不足时不做收获。
		if (TweakifyModConfig.HARVEST_EXPERIENCE_COST.equals(functions.rightClickHarvestExperienceType)
			&& !player.getAbilities().instabuild
			&& player.experienceLevel < TweakifyModConfig.HARVEST_EXPERIENCE_MAX) {
			return null;
		}
		// 需要锄头：可可豆不受此限制。
		if (requiresHoe(functions.rightClickHarvestRequireHoe, cocoa) && !hoeInUse) {
			return null;
		}

		boolean crop = state.getBlock() instanceof CropBlock || state.getBlock() instanceof NetherWartBlock;
		if (cocoa || crop) {
			if (!isMature(state)) {
				return null;
			}
			// 手持锄头时先做范围收割；可可豆不参与范围。
			if (!cocoa && functions.rightClickHarvestRadius && hoeInUse) {
				for (BlockPos offset : radiusOffsets(shapeOf(true, stack))) {
					harvestCrop(player, level, stack, pos.offset(offset));
				}
			}
			if (!level.mayInteract(player, pos)) {
				return null;
			}
			harvestCrop(player, level, stack, pos);
			return InteractionResult.SUCCESS;
		}
		if (state.getBlock() instanceof SugarCaneBlock || state.getBlock() instanceof CactusBlock) {
			// 潜行已放行；在顶部再放甘蔗/仙人掌属于原版放置交互。
			if (hit.getDirection() == Direction.UP
				&& ((stack.getItem() == Items.SUGAR_CANE && state.getBlock() instanceof SugarCaneBlock)
					|| (stack.getItem() == Items.CACTUS && state.getBlock() instanceof CactusBlock))) {
				return null;
			}
			if (harvestStem(player, level, stack, pos, state)) {
				return InteractionResult.SUCCESS;
			}
		}
		return null;
	}

	// 收获一格成熟作物：掉落扣除一份补种物、补种、音效、耐久、饥饿与经验。
	private static boolean harvestCrop(ServerPlayer player, ServerLevel level, ItemStack stack, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!isMature(state) || !level.mayInteract(player, pos)
			|| player.blockActionRestricted(level, pos, player.gameMode())) {
			return false;
		}
		FunctionConfig functions = TweakifyMod.config().functions;
		BlockPos target = pos.immutable();
		Block original = state.getBlock();

		player.awardStat(Stats.BLOCK_MINED.get(original));
		player.awardStat(Stats.ITEM_USED.get(stack.getItem()));

		// 掉落：从原版战利品里扣掉一份补种物，其余照常弹出。
		// 方块本身没有对应物品（可可豆、下界疣）时 getCloneItemStack 会退化为空气，
		// 这两类作物显式取对应的种子/果实，避免“掉落不扣却照常补种”的复制。
		Item replant = replantItem(state, level, pos);
		boolean replantRemoved = false;
		for (ItemStack drop : Block.getDrops(state, level, pos, null, player, stack)) {
			if (!replantRemoved && replant != Items.AIR && drop.getItem() == replant) {
				drop.setCount(drop.getCount() - 1);
				replantRemoved = true;
			}
			if (!drop.isEmpty()) {
				Block.popResource(level, target, drop);
			}
		}
		state.spawnAfterBreak(level, pos, stack, true);

		if (replantRemoved) {
			BlockState replanted = replantState(state);
			level.setBlockAndUpdate(target, replanted);
			level.playSound(null, target,
				original instanceof NetherWartBlock ? SoundEvents.NETHER_WART_PLANTED : SoundEvents.CROP_PLANTED,
				SoundSource.BLOCKS, 1.0F, 1.0F);
			player.awardStat(Stats.ITEM_USED.get(replant));
		} else {
			// 掉落里没有补种物（如掉落被时运改空）：不凭空补种，按普通收获移除方块。
			level.removeBlock(target, false);
		}

		if (isHoe(stack)) {
			stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}
		player.causeFoodExhaustion(harvestExhaustion(functions.rightClickHarvestHungerLevel));
		settleExperience(player, level, target, functions.rightClickHarvestExperienceType);
		return true;
	}

	// 收获甘蔗/仙人掌：从最底部向上数第二节开始打断，保留底部植株继续生长。
	private static boolean harvestStem(ServerPlayer player, ServerLevel level, ItemStack stack, BlockPos pos,
			BlockState state) {
		Block block = state.getBlock();
		BlockPos bottom = pos;
		while (level.getBlockState(bottom.below()).is(block)) {
			bottom = bottom.below();
		}
		// 只有一格高时不处理，避免把整株打掉。
		if (!level.getBlockState(bottom.above()).is(block)) {
			return false;
		}
		BlockPos breakPos = bottom.above(1).immutable();
		if (!level.mayInteract(player, breakPos)
			|| player.blockActionRestricted(level, breakPos, player.gameMode())) {
			return false;
		}
		FunctionConfig functions = TweakifyMod.config().functions;
		BlockState breakState = level.getBlockState(breakPos);

		player.awardStat(Stats.BLOCK_MINED.get(breakState.getBlock()));
		player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
		for (ItemStack drop : Block.getDrops(breakState, level, breakPos, null, player, stack)) {
			if (!drop.isEmpty()) {
				Block.popResource(level, breakPos, drop);
			}
		}
		breakState.spawnAfterBreak(level, breakPos, stack, true);
		level.removeBlock(breakPos, false);

		if (isHoe(stack)) {
			stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}
		player.causeFoodExhaustion(harvestExhaustion(functions.rightClickHarvestHungerLevel));
		settleExperience(player, level, breakPos, functions.rightClickHarvestExperienceType);
		return true;
	}

	// 经验结算：消耗时扣 0 ~ 2 点，奖励时掉落 0 ~ 2 点经验球。
	private static void settleExperience(ServerPlayer player, ServerLevel level, BlockPos pos, String experienceType) {
		int amount = player.getRandom().nextInt(TweakifyModConfig.HARVEST_EXPERIENCE_MAX + 1);
		if (amount <= 0) {
			return;
		}
		if (TweakifyModConfig.HARVEST_EXPERIENCE_COST.equals(experienceType)) {
			player.giveExperiencePoints(-amount);
		} else if (TweakifyModConfig.HARVEST_EXPERIENCE_REWARD.equals(experienceType)) {
			ExperienceOrb.award(level, Vec3.atCenterOf(pos), amount);
		}
	}

	// 成熟的作物是否可收割：可可豆/普通作物/下界疣按最大年龄判断。
	private static boolean isMature(BlockState state) {
		if (state.getBlock() instanceof CocoaBlock) {
			return isMatureAge(state.getValue(CocoaBlock.AGE), CocoaBlock.MAX_AGE);
		}
		if (state.getBlock() instanceof CropBlock crop) {
			return isMatureAge(crop.getAge(state), crop.getMaxAge());
		}
		if (state.getBlock() instanceof NetherWartBlock) {
			return isMatureAge(state.getValue(NetherWartBlock.AGE), NetherWartBlock.MAX_AGE);
		}
		return false;
	}

	// 补种物：方块没有对应物品时（可可豆、下界疣）显式取对应种子/果实；
	// 普通作物走 getCloneItemStack（CropBlock 覆写为基种子），模组作物可继续覆写。
	private static Item replantItem(BlockState state, ServerLevel level, BlockPos pos) {
		if (state.getBlock() instanceof CocoaBlock) {
			return Items.COCOA_BEANS;
		}
		if (state.getBlock() instanceof NetherWartBlock) {
			return Items.NETHER_WART;
		}
		return state.getCloneItemStack(level, pos, true).getItem();
	}

	// 补种状态：用年龄属性回到 0，保留作物上的额外属性（如模组棚架）。
	private static BlockState replantState(BlockState state) {
		if (state.getBlock() instanceof CocoaBlock) {
			return state.setValue(CocoaBlock.AGE, 0);
		}
		if (state.getBlock() instanceof CropBlock crop) {
			return state.setValue(((CropBlockAccessor) crop).tweakify$getAgeProperty(), 0);
		}
		if (state.getBlock() instanceof NetherWartBlock) {
			return state.setValue(NetherWartBlock.AGE, 0);
		}
		return state;
	}

	// 锄头判定：物品标签或方块转换组件（与更广泛的自定义锄头兼容）。
	static boolean isHoe(ItemStack stack) {
		if (stack.is(ItemTags.HOES)) {
			return true;
		}
		Holder<BlockTransformer> transformer = stack.get(DataComponents.BLOCK_TRANSFORMER);
		return transformer != null && transformer.is(BlockTransformers.HOE);
	}
}
