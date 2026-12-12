package com.gtzc.tweakify.client.render;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 收藏虚影的物品配色：只压暗物品纹理，不影响槽位背景。
 *
 * <p>26.3 的物品在 GUI 里先渲染进 {@code GuiItemAtlas}，再用 {@code BlitRenderState}
 * 的 ARGB 颜色调制贴图；把该颜色从白色改成灰色即可让物品变暗，而贴图透明像素
 * 保持透明，因此槽位底纹与边框不会被一起压暗。
 *
 * <p>位置集合按帧维护：容器界面提取槽位时登记虚影槽位，GUI 渲染器随后按坐标取色；
 * 下一个客户端 tick 开始时清空，避免影响其它界面。
 */
public final class GhostItemTint {
	// 白色(-1)按此颜色调制：约 44% 亮度，与“虚影”观感一致。
	private static final int GHOST_COLOR = 0xFF707070;

	private static final Set<Long> POSITIONS = ConcurrentHashMap.newKeySet();

	private GhostItemTint() {
	}

	// 客户端 tick 开始：丢弃上一帧的虚影位置。
	public static void beginFrame() {
		POSITIONS.clear();
	}

	// 登记一个虚影物品的屏幕坐标（与 GuiGraphicsExtractor.item 的 x/y 一致）。
	public static void mark(int x, int y) {
		POSITIONS.add(key(x, y));
	}

	// 该坐标的物品是否应使用虚影暗色；未登记时保持原色。
	public static int tint(int x, int y, int original) {
		return POSITIONS.contains(key(x, y)) ? GHOST_COLOR : original;
	}

	private static long key(int x, int y) {
		return ((long) x << 32) | (y & 0xFFFFFFFFL);
	}
}
