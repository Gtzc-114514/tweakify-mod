package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.mixin.BlockBehaviourRandomTickAccess;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.List;

/**
 * 更好的骨粉催熟：补齐原版（Java 版）不能用骨粉的方块，行为对齐基岩版与
 * Universal Bone Meal。
 *
 * <p>甘蔗：一次骨粉把整株催到最高 3 格（只消耗 1 个骨粉）。
 * 花：对一格高的花使用骨粉，在周围长出一片相同的花（凋零玫瑰除外）。
 * 其余子项分别对齐 Universal Bone Meal：仙人掌、藤蔓、下界疣、睡莲、枯死灌木、
 * 珊瑚、紫颂、菌丝、泥土、灰化土与孢子花。
 *
 * <p>通过 {@code BoneMealItem.growCrop} 的 {@code @WrapMethod} 接入，返回 {@code null} 表示
 * 不是本功能处理的方块，交回原版逻辑。世界改动只在服务端执行，客户端只做预测。
 */
public final class BetterBoneMeal {
	// 骨粉成功的粒子数量与扩散范围（与原版 addGrowthParticles 的量级一致）。
	private static final int GROWTH_PARTICLES = 45;
	private static final double PARTICLE_RADIUS = 1.5;
	private static final double PARTICLE_Y_SPREAD = 0.5;

	// 仙人掌：与基岩版一致最高 3 格；顶部小概率长出仙人掌花。
	private static final int CACTUS_MAX_HEIGHT = 3;
	private static final float CACTUS_FLOWER_CHANCE = 0.1f;

	// 藤蔓：一次骨粉最多向下延伸 5 格。
	private static final int VINE_GROWTH_LENGTH = 5;

	// 睡莲与枯死灌木：单次最多扩散数量与随机取点半径。
	private static final int LILY_PAD_COUNT = 4;
	private static final int LILY_PAD_RADIUS = 3;
	private static final int DEAD_BUSH_COUNT = 4;
	private static final int DEAD_BUSH_RADIUS = 2;

	// 珊瑚：40 % 成功率（与参考实现的 PlacedFeatureBehavior 一致），最多补 3 格。
	private static final float CORAL_SUCCESS_CHANCE = 0.4f;
	private static final int CORAL_COUNT = 3;
	private static final int CORAL_RADIUS = 2;

	// 菌丝：单次最多长出 3 朵蘑菇。
	private static final int MUSHROOM_COUNT = 3;
	private static final int MUSHROOM_RADIUS = 1;

	// 灰化土：单次最多长出 8 株蕨/甜浆果丛。
	private static final int PODZOL_PLANT_COUNT = 8;
	private static final int PODZOL_PLANT_RADIUS = 4;

	private BetterBoneMeal() {
	}

	// 返回 null = 不归本功能处理；true/false = 已处理并给出最终结果。
	public static Boolean tryGrow(ItemStack stack, Level level, BlockPos pos) {
		TweakifyModConfig config = TweakifyMod.config();
		if (!config.functions.betterBoneMeal) {
			return null;
		}
		// 远程服务器没有本模组的服务端注入：客户端不要虚假预测成功，交还原版行为。
		if (level.isClientSide() && !Minecraft.getInstance().hasSingleplayerServer()) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		Block block = state.getBlock();
		if (config.functions.boneMealSugarCane && state.is(Blocks.SUGAR_CANE)) {
			return growSugarCane(stack, level, pos);
		}
		if (config.functions.boneMealFlowers && block instanceof FlowerBlock) {
			int count = Math.max(TweakifyModConfig.MIN_BONE_MEAL_FLOWER_COUNT,
				Math.min(TweakifyModConfig.MAX_BONE_MEAL_FLOWER_COUNT, config.functions.boneMealFlowerCount));
			int radius = Math.max(TweakifyModConfig.MIN_BONE_MEAL_FLOWER_RADIUS,
				Math.min(TweakifyModConfig.MAX_BONE_MEAL_FLOWER_RADIUS, config.functions.boneMealFlowerRadius));
			return spreadFlowers(stack, level, pos, state, count, radius);
		}
		if (config.functions.boneMealCactus && state.is(Blocks.CACTUS)) {
			return growCactus(stack, level, pos);
		}
		if (config.functions.boneMealVines && state.is(Blocks.VINE)) {
			return growVines(stack, level, pos);
		}
		if (config.functions.boneMealNetherWart && state.is(Blocks.NETHER_WART)) {
			return growNetherWart(stack, level, pos, state);
		}
		if (config.functions.boneMealLilyPads && state.is(Blocks.LILY_PAD)) {
			return spreadLilyPads(stack, level, pos);
		}
		if (config.functions.boneMealDeadBushes && state.is(Blocks.DEAD_BUSH)) {
			return spreadDeadBushes(stack, level, pos);
		}
		if (config.functions.boneMealCorals) {
			Block plant = coralPlantOf(block);
			if (plant != null) {
				return spreadCorals(stack, level, pos, plant);
			}
		}
		if (config.functions.boneMealChorus && (state.is(Blocks.CHORUS_FLOWER) || state.is(Blocks.CHORUS_PLANT))) {
			return growChorus(stack, level, pos);
		}
		if (config.functions.boneMealMycelium && state.is(Blocks.MYCELIUM)) {
			return scatterMushrooms(stack, level, pos);
		}
		if (config.functions.boneMealDirt && state.is(Blocks.DIRT)) {
			return convertDirt(stack, level, pos);
		}
		if (config.functions.boneMealPodzol && state.is(Blocks.PODZOL)) {
			return growPodzolVegetation(stack, level, pos);
		}
		if (config.functions.boneMealSporeBlossoms && state.is(Blocks.SPORE_BLOSSOM)) {
			return dropSporeBlossom(stack, level, pos);
		}
		return null;
	}

	// 甘蔗：从被点击的那一节向上/向下找到整株，一次补齐到 3 格。
	private static boolean growSugarCane(ItemStack stack, Level level, BlockPos clickedPos) {
		BlockPos base = clickedPos;
		while (level.getBlockState(base.below()).is(Blocks.SUGAR_CANE)) {
			base = base.below();
		}
		BlockPos top = base;
		int height = 1;
		while (level.getBlockState(top.above()).is(Blocks.SUGAR_CANE)) {
			top = top.above();
			height++;
		}
		if (height >= 3) {
			return false;
		}

		// 上方空间可能只够长 1 格：能长多少长多少，一个骨粉只消耗一次。
		int available = 0;
		BlockPos growPos = top.above();
		while (height + available < 3 && !level.isOutsideBuildHeight(growPos)
			&& level.isEmptyBlock(growPos)) {
			available++;
			growPos = growPos.above();
		}
		if (available == 0) {
			return false;
		}

		if (level instanceof ServerLevel serverLevel) {
			BlockPos cursor = top.above();
			BlockState caneState = Blocks.SUGAR_CANE.defaultBlockState();
			int placed = 0;
			for (int i = 0; i < available; i++) {
				if (serverLevel.setBlockAndUpdate(cursor, caneState)) {
					placed++;
				}
				cursor = cursor.above();
			}
			// 所有位置都写入失败时不能白扣骨粉。
			if (placed == 0) {
				return false;
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, clickedPos);
		}
		return true;
	}

	// 花：像基岩版一样在周围扩散同类花，数量与半径由子项控制；没有可生长的位置时不消耗骨粉。
	private static boolean spreadFlowers(ItemStack stack, Level level, BlockPos origin, BlockState flowerState,
									   int count, int radius) {
		// 基岩版的骨粉对凋零玫瑰无效。
		if (flowerState.is(Blocks.WITHER_ROSE)) {
			return false;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			// 客户端只做预测：有任何可扩散位置就返回成功，让手臂正常挥动。
			return hasFlowerSpot(level, origin, flowerState, radius);
		}

		RandomSource random = serverLevel.getRandom();
		// 先收集全部合法位置，再随机选最多 count 个：只要客户端预测有一个位置，服务端就一定能种下至少一朵。
		List<BlockPos> candidates = new ArrayList<>();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos pos = origin.offset(dx, 0, dz);
				if (serverLevel.isEmptyBlock(pos) && flowerState.canSurvive(serverLevel, pos)) {
					candidates.add(pos);
				}
			}
		}
		if (candidates.isEmpty()) {
			return false;
		}

		int placeCount = Math.min(count, candidates.size());
		for (int i = 0; i < placeCount; i++) {
			BlockPos pos = candidates.remove(random.nextInt(candidates.size()));
			serverLevel.setBlockAndUpdate(pos, flowerState);
		}
		stack.shrink(1);
		spawnGrowthParticles(serverLevel, origin);
		return true;
	}

	// 客户端预测用的确定性检查：指定半径内是否存在可放置同类花的位置。
	private static boolean hasFlowerSpot(Level level, BlockPos origin, BlockState flowerState, int radius) {
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos pos = origin.offset(dx, 0, dz);
				if (level.isEmptyBlock(pos) && flowerState.canSurvive(level, pos)) {
					return true;
				}
			}
		}
		return false;
	}

	// 仙人掌：从被点击的那一节找到整株，一次长 1 ~ 2 格；顶层小概率替换为仙人掌花。
	private static boolean growCactus(ItemStack stack, Level level, BlockPos clickedPos) {
		BlockPos base = clickedPos;
		while (level.getBlockState(base.below()).is(Blocks.CACTUS)) {
			base = base.below();
		}
		BlockPos top = base;
		int height = 1;
		while (level.getBlockState(top.above()).is(Blocks.CACTUS)) {
			top = top.above();
			height++;
		}
		// 顶部已经结了仙人掌花：不再往上长。
		if (level.getBlockState(top.above()).is(Blocks.CACTUS_FLOWER) || height >= CACTUS_MAX_HEIGHT) {
			return false;
		}

		int available = 0;
		BlockPos growPos = top.above();
		while (height + available < CACTUS_MAX_HEIGHT && !level.isOutsideBuildHeight(growPos)
			&& level.isEmptyBlock(growPos)) {
			available++;
			growPos = growPos.above();
		}
		if (available == 0) {
			return false;
		}

		if (!(level instanceof ServerLevel serverLevel)) {
			return true;
		}
		RandomSource random = serverLevel.getRandom();
		int placeCount = Math.min(available, 1 + random.nextInt(2));
		BlockPos cursor = top.above();
		BlockState cactusState = Blocks.CACTUS.defaultBlockState();
		int placed = 0;
		for (int i = 0; i < placeCount; i++) {
			boolean last = i == placeCount - 1;
			if (last && random.nextFloat() < CACTUS_FLOWER_CHANCE) {
				BlockState flowerState = Blocks.CACTUS_FLOWER.defaultBlockState();
				if (flowerState.canSurvive(serverLevel, cursor)
					&& serverLevel.setBlockAndUpdate(cursor, flowerState)) {
					placed++;
					break;
				}
			}
			if (!serverLevel.setBlockAndUpdate(cursor, cactusState)) {
				break;
			}
			placed++;
			cursor = cursor.above();
		}
		if (placed == 0) {
			return false;
		}
		stack.shrink(1);
		spawnGrowthParticles(serverLevel, clickedPos);
		return true;
	}

	// 藤蔓：从被点击的那一节向下延伸，最多 5 格；每格都要计算真实可依附面。
	private static boolean growVines(ItemStack stack, Level level, BlockPos origin) {
		BlockState sourceState = level.getBlockState(origin);
		List<BlockState> states = new ArrayList<>();
		BlockState parentState = sourceState;
		BlockPos cursor = origin.below();
		while (states.size() < VINE_GROWTH_LENGTH && !level.isOutsideBuildHeight(cursor)
			&& level.isEmptyBlock(cursor)) {
			BlockState grown = vineGrowthState(level, cursor, parentState);
			if (grown == null) {
				break;
			}
			states.add(grown);
			parentState = grown;
			cursor = cursor.below();
		}
		if (states.isEmpty()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			cursor = origin.below();
			int placed = 0;
			for (BlockState grown : states) {
				if (!serverLevel.setBlockAndUpdate(cursor, grown)) {
					break;
				}
				placed++;
				cursor = cursor.below();
			}
			if (placed == 0) {
				return false;
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, origin);
		}
		return true;
	}

	// 计算目标格可存活的藤蔓状态：一是继承上方藤蔓已有水平面（原版允许下方藤蔓沿用上方同一面），
	// 二是补上目标格真实贴墙的支撑面；UP 只在正上方是完整方块时成立，
	// 否则只有 UP=true 的藤蔓会被 updateShape 直接清成空气。
	private static BlockState vineGrowthState(Level level, BlockPos pos, BlockState parentState) {
		BlockState grown = Blocks.VINE.defaultBlockState()
			.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER));
		boolean up = VineBlock.isAcceptableNeighbour(level, pos.above(), Direction.DOWN);
		grown = grown.setValue(VineBlock.UP, up);
		boolean hasFace = up;
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BooleanProperty property = VineBlock.getPropertyForFace(direction);
			boolean inherited = parentState.getValue(property);
			boolean supported = VineBlock.isAcceptableNeighbour(
				level, pos.relative(direction), direction.getOpposite());
			if (inherited || supported) {
				grown = grown.setValue(property, true);
				hasFace = true;
			}
		}
		return hasFace && grown.canSurvive(level, pos) ? grown : null;
	}

	// 下界疣：进阶一级；已经成熟时不消耗骨粉。
	private static boolean growNetherWart(ItemStack stack, Level level, BlockPos pos, BlockState state) {
		int age = state.getValue(NetherWartBlock.AGE);
		if (age >= NetherWartBlock.MAX_AGE) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			serverLevel.setBlockAndUpdate(pos, state.setValue(NetherWartBlock.AGE, age + 1));
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, pos);
		}
		return true;
	}

	// 睡莲：在水面上扩散同类睡莲，最多 4 片。
	private static boolean spreadLilyPads(ItemStack stack, Level level, BlockPos origin) {
		BlockState lilyState = Blocks.LILY_PAD.defaultBlockState();
		List<BlockPos> candidates = collectLilySpots(level, origin, lilyState);
		if (candidates.isEmpty()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			for (BlockPos pos : candidates) {
				serverLevel.setBlockAndUpdate(pos, lilyState);
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, origin);
		}
		return true;
	}

	// 睡莲候选位置：水面上的空气格，最多 LILY_PAD_COUNT 片。
	private static List<BlockPos> collectLilySpots(Level level, BlockPos origin, BlockState lilyState) {
		List<BlockPos> candidates = new ArrayList<>();
		for (int dx = -LILY_PAD_RADIUS; dx <= LILY_PAD_RADIUS && candidates.size() < LILY_PAD_COUNT; dx++) {
			for (int dz = -LILY_PAD_RADIUS; dz <= LILY_PAD_RADIUS && candidates.size() < LILY_PAD_COUNT; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos pos = origin.offset(dx, 0, dz);
				if (level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.WATER)
					&& lilyState.canSurvive(level, pos)) {
					candidates.add(pos);
				}
			}
		}
		return candidates;
	}

	// 枯死灌木：在附近的沙/土上扩散同类枯死灌木，最多 4 株。
	private static boolean spreadDeadBushes(ItemStack stack, Level level, BlockPos origin) {
		BlockState bushState = Blocks.DEAD_BUSH.defaultBlockState();
		List<BlockPos> candidates = collectSurvivable(level, origin, bushState,
			DEAD_BUSH_COUNT, DEAD_BUSH_RADIUS);
		if (candidates.isEmpty()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			for (BlockPos pos : candidates) {
				serverLevel.setBlockAndUpdate(pos, bushState);
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, origin);
		}
		return true;
	}

	// 珊瑚：与参考实现一致按 40 % 成功率在水里补种同类珊瑚，最多 3 格。
	private static boolean spreadCorals(ItemStack stack, Level level, BlockPos origin, Block plant) {
		BlockState coralState = plant.defaultBlockState();
		List<BlockPos> candidates = collectCoralSpots(level, origin, coralState);
		if (candidates.isEmpty()) {
			return false;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			// 客户端只做预测：有可补种的位置就返回成功。
			return true;
		}
		if (serverLevel.getRandom().nextFloat() >= CORAL_SUCCESS_CHANCE) {
			return false;
		}
		RandomSource random = serverLevel.getRandom();
		int placeCount = Math.min(CORAL_COUNT, candidates.size());
		int placed = 0;
		for (int i = 0; i < placeCount; i++) {
			BlockPos pos = candidates.remove(random.nextInt(candidates.size()));
			if (serverLevel.setBlockAndUpdate(pos, coralState)) {
				placed++;
			}
		}
		if (placed == 0) {
			return false;
		}
		stack.shrink(1);
		spawnGrowthParticles(serverLevel, origin);
		return true;
	}

	// 珊瑚补种位置：附近的水方块，且同类珊瑚植株可以在那里存活。
	private static List<BlockPos> collectCoralSpots(Level level, BlockPos origin, BlockState coralState) {
		List<BlockPos> candidates = new ArrayList<>();
		for (int dx = -CORAL_RADIUS; dx <= CORAL_RADIUS; dx++) {
			for (int dz = -CORAL_RADIUS; dz <= CORAL_RADIUS; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					if (dx == 0 && dz == 0 && dy == 0) {
						continue;
					}
					BlockPos pos = origin.offset(dx, dy, dz);
					if (level.getBlockState(pos).is(Blocks.WATER) && coralState.canSurvive(level, pos)) {
						candidates.add(pos);
					}
				}
			}
		}
		return candidates;
	}

	// 紫颂：让紫颂花/植株执行一次原版随机刻生长；客户端只做预测。
	private static boolean growChorus(ItemStack stack, Level level, BlockPos pos) {
		BlockPos flowerPos = chorusFlowerPos(level, pos);
		if (flowerPos == null) {
			return false;
		}
		BlockState flowerState = level.getBlockState(flowerPos);
		// 已死亡（AGE=5）的紫颂花随机刻会直接返回，两端都不应再消耗骨粉。
		if (flowerState.getValue(ChorusFlowerBlock.AGE) >= ChorusFlowerBlock.DEAD_AGE) {
			return false;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return true;
		}
		((BlockBehaviourRandomTickAccess) flowerState.getBlock()).tweakify$randomTick(
			flowerState, serverLevel, flowerPos, serverLevel.getRandom());
		stack.shrink(1);
		spawnGrowthParticles(serverLevel, pos);
		return true;
	}

	// 点击紫颂花时直接使用；点击植株时向上找到顶端的紫颂花，找不到返回 null。
	private static BlockPos chorusFlowerPos(Level level, BlockPos pos) {
		BlockPos cursor = pos;
		if (level.getBlockState(cursor).is(Blocks.CHORUS_FLOWER)) {
			return cursor;
		}
		while (level.getBlockState(cursor).is(Blocks.CHORUS_PLANT)) {
			cursor = cursor.above();
		}
		return level.getBlockState(cursor).is(Blocks.CHORUS_FLOWER) ? cursor : null;
	}

	// 菌丝：在附近的固体方块上长出红色/棕色蘑菇，最多 3 朵。
	private static boolean scatterMushrooms(ItemStack stack, Level level, BlockPos origin) {
		List<BlockPos> spots = new ArrayList<>();
		for (int dx = -MUSHROOM_RADIUS; dx <= MUSHROOM_RADIUS; dx++) {
			for (int dz = -MUSHROOM_RADIUS; dz <= MUSHROOM_RADIUS; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					if (dx == 0 && dz == 0 && dy == 0) {
						continue;
					}
					BlockPos pos = origin.offset(dx, dy, dz);
					if (level.isEmptyBlock(pos)
						&& Blocks.RED_MUSHROOM.defaultBlockState().canSurvive(level, pos)) {
						spots.add(pos);
					}
				}
			}
		}
		if (spots.isEmpty()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			RandomSource random = serverLevel.getRandom();
			int placeCount = Math.min(MUSHROOM_COUNT, spots.size());
			for (int i = 0; i < placeCount; i++) {
				BlockPos pos = spots.remove(random.nextInt(spots.size()));
				Block mushroom = random.nextBoolean() ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM;
				serverLevel.setBlockAndUpdate(pos, mushroom.defaultBlockState());
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, origin);
		}
		return true;
	}

	// 泥土：邻接草方块或菌丝时，把被点击的泥土转换成同一种方块（对齐参考实现的邻居转换）。
	private static boolean convertDirt(ItemStack stack, Level level, BlockPos pos) {
		Block target = null;
		for (BlockPos neighbor : List.of(pos.above(), pos.below(), pos.north(), pos.south(),
			pos.east(), pos.west())) {
			BlockState state = level.getBlockState(neighbor);
			if (state.is(Blocks.GRASS_BLOCK)) {
				target = Blocks.GRASS_BLOCK;
				break;
			}
			if (state.is(Blocks.MYCELIUM)) {
				target = Blocks.MYCELIUM;
			}
		}
		if (target == null) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			serverLevel.setBlockAndUpdate(pos, target.defaultBlockState());
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, pos);
		}
		return true;
	}

	// 灰化土：在附近的灰化土上方长出蕨或甜浆果丛，最多 8 株。
	private static boolean growPodzolVegetation(ItemStack stack, Level level, BlockPos origin) {
		List<BlockPos> spots = new ArrayList<>();
		for (int dx = -PODZOL_PLANT_RADIUS; dx <= PODZOL_PLANT_RADIUS; dx++) {
			for (int dz = -PODZOL_PLANT_RADIUS; dz <= PODZOL_PLANT_RADIUS; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					BlockPos pos = origin.offset(dx, dy, dz);
					if (level.isEmptyBlock(pos)
						&& level.getBlockState(pos.below()).is(Blocks.PODZOL)
						&& Blocks.FERN.defaultBlockState().canSurvive(level, pos)) {
						spots.add(pos);
					}
				}
			}
		}
		if (spots.isEmpty()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			RandomSource random = serverLevel.getRandom();
			int placeCount = Math.min(PODZOL_PLANT_COUNT, spots.size());
			for (int i = 0; i < placeCount; i++) {
				BlockPos pos = spots.remove(random.nextInt(spots.size()));
				BlockState plant = podzolPlant(random);
				if (plant.canSurvive(serverLevel, pos)) {
					serverLevel.setBlockAndUpdate(pos, plant);
				}
			}
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, origin);
		}
		return true;
	}

	// 灰化土植被权重与参考实现一致：蕨 120、甜浆果丛 26（年龄 0~3 权重 12/8/4/2）。
	private static BlockState podzolPlant(RandomSource random) {
		int roll = random.nextInt(146);
		if (roll < 120) {
			return Blocks.FERN.defaultBlockState();
		}
		int berryRoll = roll - 120;
		int age;
		if (berryRoll < 12) {
			age = 0;
		} else if (berryRoll < 20) {
			age = 1;
		} else if (berryRoll < 24) {
			age = 2;
		} else {
			age = 3;
		}
		return Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, age);
	}

	// 孢子花：掉落一朵孢子花物品（对齐参考实现的战利品产出）。
	private static boolean dropSporeBlossom(ItemStack stack, Level level, BlockPos pos) {
		if (level instanceof ServerLevel serverLevel) {
			Block.popResource(serverLevel, pos, new ItemStack(Blocks.SPORE_BLOSSOM));
			stack.shrink(1);
			spawnGrowthParticles(serverLevel, pos);
		}
		return true;
	}

	// 在水平半径内收集满足“空气 + 可存活”的位置，最多 limit 个。
	private static List<BlockPos> collectSurvivable(Level level, BlockPos origin, BlockState state,
													int limit, int radius) {
		List<BlockPos> candidates = new ArrayList<>();
		for (int dx = -radius; dx <= radius && candidates.size() < limit; dx++) {
			for (int dz = -radius; dz <= radius && candidates.size() < limit; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos pos = origin.offset(dx, 0, dz);
				if (level.isEmptyBlock(pos) && state.canSurvive(level, pos)) {
					candidates.add(pos);
				}
			}
		}
		return candidates;
	}

	// 珊瑚方块/植株/扇 → 对应的珊瑚植株；不是珊瑚时返回 null。
	private static Block coralPlantOf(Block block) {
		if (block == Blocks.TUBE_CORAL || block == Blocks.TUBE_CORAL_FAN
			|| block == Blocks.TUBE_CORAL_BLOCK || block == Blocks.TUBE_CORAL_WALL_FAN) {
			return Blocks.TUBE_CORAL;
		}
		if (block == Blocks.BRAIN_CORAL || block == Blocks.BRAIN_CORAL_FAN
			|| block == Blocks.BRAIN_CORAL_BLOCK || block == Blocks.BRAIN_CORAL_WALL_FAN) {
			return Blocks.BRAIN_CORAL;
		}
		if (block == Blocks.BUBBLE_CORAL || block == Blocks.BUBBLE_CORAL_FAN
			|| block == Blocks.BUBBLE_CORAL_BLOCK || block == Blocks.BUBBLE_CORAL_WALL_FAN) {
			return Blocks.BUBBLE_CORAL;
		}
		if (block == Blocks.FIRE_CORAL || block == Blocks.FIRE_CORAL_FAN
			|| block == Blocks.FIRE_CORAL_BLOCK || block == Blocks.FIRE_CORAL_WALL_FAN) {
			return Blocks.FIRE_CORAL;
		}
		if (block == Blocks.HORN_CORAL || block == Blocks.HORN_CORAL_FAN
			|| block == Blocks.HORN_CORAL_BLOCK || block == Blocks.HORN_CORAL_WALL_FAN) {
			return Blocks.HORN_CORAL;
		}
		return null;
	}

	// 甘蔗/花等都不是 BonemealableBlock，原版 1505 事件不会产生粒子，这里由服务端补发一份。
	private static void spawnGrowthParticles(ServerLevel level, BlockPos pos) {
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
			pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
			GROWTH_PARTICLES, PARTICLE_RADIUS, PARTICLE_Y_SPREAD, PARTICLE_RADIUS, 0.0);
	}
}
