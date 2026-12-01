package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 连接方块轮廓：把门、床、双箱、双层植物等由多个方块组成的整体合并成一个轮廓，
 * 准星只命中其中一格时也能像基岩版一样描出整体。
 *
 * <p>合并结果仍以命中方块的坐标为原点：相邻方块的形状按相对偏移平移后与当前形状取并集，
 * 渲染层的 pose 已经平移到该方块，因此不需要修改渲染代码。
 * 门是例外：按 2 格视觉高度描边，而不是原版约 1.5 格的碰撞形状。
 */
public final class ConnectedBlockOutlineState {
	// 合并形状缓存：键包含准星方块、邻居状态、世界/玩家身份与门高度配置；
	// 小 LRU 足够（同一时刻只有一个准星目标），不持有世界或玩家引用。
	private static final MergedShapeCache CACHE = new MergedShapeCache();
	// 邻居坐标复用：准星连续多帧指向同一方块时避免每帧创建 BlockPos。
	// 仅客户端渲染线程访问（准星轮廓提取）：不做同步。
	private static final BlockPos.MutableBlockPos NEIGHBOR = new BlockPos.MutableBlockPos();
	// 上一次命中的快速路径：目标、邻居状态与门高度开关都不变时直接返回上次结果，
	// 避免每帧组装邻居列表、缓存键与构建 lambda。只保存坐标/状态，不持有世界引用。
	private static boolean lastShapeKnown;
	private static int lastLevelIdentity;
	private static int lastPlayerIdentity;
	private static long lastPackedPos;
	private static BlockState lastState;
	private static BlockState lastNeighborState;
	private static boolean lastDoorFullHeight;
	private static VoxelShape lastShape;

	private ConnectedBlockOutlineState() {
	}

	// 当前方块是否属于需要合并的“连接方块”，并受对应类别开关限制。
	public static boolean isSupported(BlockState state) {
		if (state == null) {
			return false;
		}
		TweakifyModConfig config = TweakifyMod.config();
		if (state.getBlock() instanceof DoorBlock) {
			return config.modified.connectedBlockOutlineDoors;
		}
		if (state.getBlock() instanceof AbstractBedBlock) {
			return config.modified.connectedBlockOutlineBeds;
		}
		if (state.getBlock() instanceof ChestBlock) {
			return config.modified.connectedBlockOutlineChests;
		}
		if (state.getBlock() instanceof DoublePlantBlock) {
			return config.modified.connectedBlockOutlinePlants;
		}
		return false;
	}

	// 与当前方块构成整体的相邻位置；不查世界，只依据方块状态。
	// 复用 NEIGHBOR 只是为了少一次分配；本类与缓存一样仅渲染线程访问。
	public static List<BlockPos> connectedPositions(BlockState state, BlockPos pos) {
		if (!isSupported(state)) {
			return List.of();
		}
		return neighborPosition(state, pos, NEIGHBOR) ? List.of(NEIGHBOR.immutable()) : List.of();
	}

	// 邻居位置：所有受支持方块最多一个连接位置；写入调用方给的复用坐标。
	// 返回 false 表示没有连接位置（例如独立单箱）。
	static boolean neighborPosition(BlockState state, BlockPos pos, BlockPos.MutableBlockPos out) {
		if (state.getBlock() instanceof DoorBlock) {
			out.setWithOffset(pos, state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
				? Direction.UP : Direction.DOWN);
			return true;
		}
		if (state.getBlock() instanceof AbstractBedBlock) {
			out.setWithOffset(pos, AbstractBedBlock.getConnectedDirection(state));
			return true;
		}
		if (state.getBlock() instanceof ChestBlock) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type == ChestType.SINGLE) {
				return false;
			}
			// 双箱的连接位置 = 朝向按左右类型旋转后的相邻格（与原版 getConnectedBlockPos 等价）。
			out.setWithOffset(pos, ChestBlock.getConnectedDirection(state));
			return true;
		}
		if (state.getBlock() instanceof DoublePlantBlock) {
			out.setWithOffset(pos, state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER
				? Direction.UP : Direction.DOWN);
			return true;
		}
		return false;
	}

	// 合并后的轮廓；没有可合并的相邻方块时返回 null，调用方保留原轮廓。
	public static VoxelShape mergedShape(BlockState state, BlockPos pos, BlockGetter level) {
		return mergedShape(state, pos, level, 0);
	}

	// 重载：playerIdentity 由调用方传 System.identityHashCode(player)，避免缓存持有玩家引用。
	// 该身份是预留维度：合并形状只由方块状态决定，不随玩家变化；保留它便于未来按玩家隔离
	// 缓存生命周期，代价是换玩家时多一次构建，但形状结果不变。
	public static VoxelShape mergedShape(BlockState state, BlockPos pos, BlockGetter level,
			int playerIdentity) {
		if (!isSupported(state)) {
			return null;
		}
		BlockPos immutablePos = pos.immutable();
		boolean doorFullHeight = doorFullHeightEnabled();
		int levelIdentity = System.identityHashCode(level);
		long packedPos = immutablePos.asLong();
		// 邻居状态既参与快速路径命中判定，也用于组装缓存键；
		// 方块更新（邻居变化）必须让快速路径失效。
		BlockState neighborState = neighborState(state, immutablePos, level);
		if (lastShapeKnown && levelIdentity == lastLevelIdentity && playerIdentity == lastPlayerIdentity
			&& packedPos == lastPackedPos && state == lastState
			&& neighborState == lastNeighborState && doorFullHeight == lastDoorFullHeight) {
			return lastShape;
		}
		// 邻居坐标在快速路径未命中时才固化：同一方块连续多帧只分配一次。
		BlockPos neighborPos = neighborState == null ? null : NEIGHBOR.immutable();
		VoxelShape shape = lookupOrBuild(state, immutablePos, level, neighborState, neighborPos,
			levelIdentity, playerIdentity, doorFullHeight);
		lastShapeKnown = true;
		lastLevelIdentity = levelIdentity;
		lastPlayerIdentity = playerIdentity;
		lastPackedPos = packedPos;
		lastState = state;
		lastNeighborState = neighborState;
		lastDoorFullHeight = doorFullHeight;
		lastShape = shape;
		return shape;
	}

	// 邻居状态：没有连接位置时返回 null；否则读取该位置的方块状态（空气也是有效状态）。
	private static BlockState neighborState(BlockState state, BlockPos pos, BlockGetter level) {
		return neighborPosition(state, pos, NEIGHBOR) ? level.getBlockState(NEIGHBOR) : null;
	}

	// 缓存查找：未命中时重建并写入；未命中只发生在目标/邻居/配置变化时。
	private static VoxelShape lookupOrBuild(BlockState state, BlockPos pos, BlockGetter level,
			BlockState neighborState, BlockPos neighborPos, int levelIdentity, int playerIdentity,
			boolean doorFullHeight) {
		List<Neighbor> neighbors = neighborState == null
			? List.of()
			: List.of(new Neighbor(neighborPos, neighborState));
		CacheKey key = new CacheKey(levelIdentity, playerIdentity, pos, state, neighbors, doorFullHeight);
		MergedShapeCache.CachedShape cached = CACHE.get(key);
		if (cached != null) {
			return cached.shape();
		}
		VoxelShape built = computeMergedShape(state, pos, level, neighbors, doorFullHeight);
		CACHE.put(key, built);
		return built;
	}

	// 无缓存重建：与原实现等价，只是邻居状态由调用方传入。
	private static VoxelShape computeMergedShape(BlockState state, BlockPos pos, BlockGetter level,
			List<Neighbor> neighbors, boolean doorFullHeight) {
		// 门的模型视觉高度是 2 格，不直接使用原版约 1.5 格的碰撞形状。
		if (state.getBlock() instanceof DoorBlock) {
			return mergedDoorShape(state, pos, level, neighbors, doorFullHeight);
		}
		VoxelShape merged = state.getShape(level, pos);
		boolean mergedAny = false;
		for (Neighbor neighbor : neighbors) {
			BlockState otherState = neighbor.state();
			// 必须“互为另一半”：只比方块类型会把相邻但未连接的同类方块也合并进来。
			if (!isCounterpart(state, otherState)) {
				continue;
			}
			VoxelShape otherShape = otherState.getShape(level, neighbor.pos());
			if (otherShape.isEmpty()) {
				continue;
			}
			merged = Shapes.or(merged, otherShape.move(
				neighbor.pos().getX() - pos.getX(),
				neighbor.pos().getY() - pos.getY(),
				neighbor.pos().getZ() - pos.getZ()));
			mergedAny = true;
		}
		return mergedAny ? merged : null;
	}

	// 配置缺失时保持 2 格视觉高度（旧行为）。
	private static boolean doorFullHeightEnabled() {
		TweakifyModConfig config = TweakifyMod.config();
		return config.modified.connectedBlockOutlineDoorFullHeight;
	}

	// 门：保留原版形状的 x/z 范围，把 y 范围扩到两格（下半 0..2，上半 -1..1）。
	// 子设置关闭时返回 null，门保持原版轮廓。
	private static VoxelShape mergedDoorShape(BlockState state, BlockPos pos, BlockGetter level,
			List<Neighbor> neighbors, boolean doorFullHeight) {
		if (!doorFullHeight) {
			return null;
		}
		if (neighbors.isEmpty() || !isCounterpart(state, neighbors.get(0).state())) {
			return null;
		}
		AABB base = state.getShape(level, pos).bounds();
		double minY = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? 0.0 : -1.0;
		return Shapes.box(base.minX, minY, base.minZ, base.maxX, minY + 2.0, base.maxZ);
	}

	// 两个状态是否互为另一半：方块相同之外，还要求连接属性互补、朝向一致。
	private static boolean isCounterpart(BlockState state, BlockState other) {
		if (other.getBlock() != state.getBlock()) {
			return false;
		}
		if (state.getBlock() instanceof DoorBlock) {
			return other.getValue(DoorBlock.HALF) != state.getValue(DoorBlock.HALF)
				&& other.getValue(DoorBlock.FACING) == state.getValue(DoorBlock.FACING);
		}
		if (state.getBlock() instanceof DoublePlantBlock) {
			return other.getValue(DoublePlantBlock.HALF) != state.getValue(DoublePlantBlock.HALF);
		}
		if (state.getBlock() instanceof AbstractBedBlock) {
			return other.getValue(AbstractBedBlock.PART) != state.getValue(AbstractBedBlock.PART)
				&& other.getValue(AbstractBedBlock.FACING) == state.getValue(AbstractBedBlock.FACING);
		}
		if (state.getBlock() instanceof ChestBlock) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type == ChestType.SINGLE) {
				return false;
			}
			ChestType otherType = other.getValue(ChestBlock.TYPE);
			// LEFT 只能配 RIGHT，RIGHT 只能配 LEFT。
			return otherType != ChestType.SINGLE && otherType != type
				&& other.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING);
		}
		return false;
	}

	// 包私有：测试之间清空缓存与快速路径，避免跨用例互相影响。
	static void resetCacheForTest() {
		CACHE.clear();
		lastShapeKnown = false;
		lastLevelIdentity = 0;
		lastPlayerIdentity = 0;
		lastPackedPos = 0L;
		lastState = null;
		lastNeighborState = null;
		lastDoorFullHeight = false;
		lastShape = null;
	}

	private record Neighbor(BlockPos pos, BlockState state) {
	}

	// playerIdentity 为预留维度：不参与合并形状结果，只影响缓存命中/生命周期。
	private record CacheKey(int levelIdentity, int playerIdentity, BlockPos pos, BlockState state,
			List<Neighbor> neighbors, boolean doorFullHeight) {
	}

	// 小型 LRU：同一时刻只有一个准星目标，8 条足够覆盖快速切换；不持有世界/玩家引用。
	// 仅客户端渲染线程访问（准星轮廓提取与渲染同线程）：不做同步。
	private static final class MergedShapeCache {
		private static final int MAX_ENTRIES = 8;
		private final Map<CacheKey, CachedShape> entries =
			new LinkedHashMap<>(MAX_ENTRIES + 1, 0.75f, true) {
				@Override
				protected boolean removeEldestEntry(Map.Entry<CacheKey, CachedShape> eldest) {
					return size() > MAX_ENTRIES;
				}
			};

		CachedShape get(CacheKey key) {
			return this.entries.get(key);
		}

		void put(CacheKey key, VoxelShape shape) {
			this.entries.put(key, new CachedShape(shape));
		}

		void clear() {
			this.entries.clear();
		}

		// null 也是有效结果（没有可合并的邻居），用包装区分“未缓存”。
		private record CachedShape(VoxelShape shape) {
		}
	}
}
