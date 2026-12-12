package com.gtzc.tweakify.config;

import java.util.List;

import static com.gtzc.tweakify.config.ConfigCatalog.*;

/**
 * 「通用」标签的配置目录条目。
 *
 * <p>条目顺序即界面顺序：调用方 {@link ConfigCatalog#buildEntries()} 按原表顺序
 * 逐段调用 addPartN。新增条目请追加到对应标签的最后一段，不要跨段搬动。
 */
final class GeneralCatalogEntries {
	private GeneralCatalogEntries() {
	}

	// 原表中的第 1 段连续条目。
	static void addPart1(List<Entry> entries) {
		// 界面语言
		entries.add(root("language"));
		entries.add(child("language", "followSystemLanguage"));
		entries.add(root("openConfigGui"));
		// 直接打开收藏标签的快捷键（纯快捷键项）。
		entries.add(root("openFavoritesGui"));
		// 标签记忆（通用标签）
		entries.add(root("rememberSelectedTab"));
		entries.add(child("rememberSelectedTab", "rememberSelectedTabFallback"));
	}

	// 原表中的第 2 段连续条目。
	static void addPart2(List<Entry> entries) {
		// 滚动列表记忆（通用标签）
		entries.add(general("scrollListMemory", true));
		entries.add(child("scrollListMemory", "scrollListMemoryPersist"));
		entries.add(child("scrollListMemory", "malilibScrollMemory"));
		entries.add(child("scrollListMemory", "modMenuScrollMemory"));
		// 配置界面交互（通用标签）：搜索关键词高亮、平滑滚动与拖动滚动（同时作用于创造栏/聊天/Mod Menu）
		// 收藏系统父项：星标样式、显隐、位置、置顶与收藏包含子项作为子设置。
		entries.add(general("favoriteSystem", false));
		entries.add(child("favoriteSystem", "favoriteStarStyle"));
		entries.add(child("favoriteSystem", "favoriteStarSize"));
		entries.add(child("favoriteSystem", "favoriteStarColor"));
		entries.add(child("favoriteSystem", "favoriteEmptyStarColor"));
		entries.add(child("favoriteSystem", "favoriteShowStars"));
		entries.add(child("favoriteSystem", "favoriteStarPosition"));
		entries.add(child("favoriteSystem", "favoritePin"));
		entries.add(child("favoriteSystem", "favoriteSourceJump"));
		entries.add(child("favoriteSystem", "favoriteGlobalSearch"));
		entries.add(child("favoriteSystem", "favoriteWorlds"));
		// 背包物品收藏：Ctrl+右键收藏、左上角星标、锁定与死亡虚影归位。
		entries.add(child("favoriteSystem", "favoriteItems"));
		entries.add(child("favoriteSystem", "favoriteItemLock"));
		entries.add(child("favoriteSystem", "favoriteItemDeathReturn"));
		entries.add(child("favoriteSystem", "favoriteIncludeChildren"));
		entries.add(general("searchHighlight", true));
		entries.add(child("searchHighlight", "searchHighlightColor"));
		entries.add(general("smoothScroll", true));
		entries.add(child("smoothScroll", "smoothScrollConfigList"));
		entries.add(child("smoothScroll", "smoothScrollCreative"));
		entries.add(child("smoothScroll", "smoothScrollChat"));
		entries.add(child("smoothScroll", "smoothScrollModMenu"));
		entries.add(child("smoothScroll", "smoothScrollAdvancements"));
		entries.add(child("smoothScroll", "smoothScrollDuration"));
		// 日志清理（通用标签）：把 logs 目录的旧归档清理到保留数量。
		entries.add(general("logCleanup", true));
		entries.add(child("logCleanup", "logCleanupKeepCount"));
		entries.add(child("logCleanup", "logCleanupOnStartup"));
		// 启动时间（通用标签）：加载完成后显示本次启动耗时。
		entries.add(general("startupTime", false));
		entries.add(child("startupTime", "startupTimeLog"));
		// 快速滚动（通用标签）：按住 Shift 滚动时放大滚轮增量。
		entries.add(general("fastScroll", false));
		entries.add(child("fastScroll", "fastScrollMultiplier"));
		// 更好的条目选择器（通用标签）：字符串列表的 ID 行提供图标与图形选择器。
		entries.add(general("betterRegistryPicker", false));
		// 可拖动资源包（通用标签）：两个列表都支持拖动排序。
		entries.add(general("draggableResourcePacks", false));
	}
}
