package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.config.options.ConfigInteger;
import fi.dy.masa.malilib.config.options.ConfigOptionList;
import fi.dy.masa.malilib.config.options.ConfigString;

/**
 * 「通用」标签的配置项声明。
 *
 * <p>字段通过 {@link TweakifyModConfigOptions} 反射按名字收集，界面顺序由
 * {@code ConfigCatalog} 决定，本文件的声明顺序不影响界面与命令顺序。
 * 新增配置项时在这里加字段，并在 {@code ConfigCatalog} 登记分类。
 */
@SuppressWarnings("unused")
public final class GeneralConfigOptions {
	private GeneralConfigOptions() {
	}

	// 打开配置界面的快捷键，默认 G + C，置顶显示。
	public static final ConfigOptionList LANGUAGE = new ConfigOptionList(
		"language", ModLanguage.ZH_CN).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean FOLLOW_SYSTEM_LANGUAGE = new ConfigBoolean(
		"followSystemLanguage", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 标签记忆：打开配置界面时停在上次选择的分类标签。
	public static final ConfigBoolean REMEMBER_SELECTED_TAB = new ConfigBoolean(
		"rememberSelectedTab", false).apply(ConfigOptionKeys.GENERAL_KEY);

	// 未记忆时的默认标签（关闭标签记忆或首次打开）。
	public static final ConfigOptionList REMEMBER_SELECTED_TAB_FALLBACK = new ConfigOptionList(
		"rememberSelectedTabFallback", ConfigGuiTab.ALL).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏系统总开关：关闭后隐藏配置行与存档列表的收藏星，可绑定快捷键。
	public static final ConfigBooleanHotkeyed FAVORITE_SYSTEM = new ConfigBooleanHotkeyed(
		"favoriteSystem", true, "", ConfigOptionKeys.TOGGLE_HOTKEY_SETTINGS).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏星样式：默认星形纹理，可选文字星形或下界之星纹理。
	public static final ConfigOptionList FAVORITE_STAR_STYLE = new ConfigOptionList(
		"favoriteStarStyle", FavoriteStarStyle.STAR_TEXTURE).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏星尺寸（12 ~ 22 像素）。
	public static final ConfigInteger FAVORITE_STAR_SIZE = new ConfigInteger(
		"favoriteStarSize", TweakifyModConfig.DEFAULT_FAVORITE_STAR_SIZE,
		TweakifyModConfig.MIN_FAVORITE_STAR_SIZE,
		TweakifyModConfig.MAX_FAVORITE_STAR_SIZE, true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 已收藏/未收藏星的颜色（仅文字星形样式生效）。
	public static final ConfigString FAVORITE_STAR_COLOR = new ConfigString(
		"favoriteStarColor", TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigString FAVORITE_EMPTY_STAR_COLOR = new ConfigString(
		"favoriteEmptyStarColor", TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR).apply(ConfigOptionKeys.GENERAL_KEY);

	// 显示配置行收藏星标：关闭后只隐藏配置行上的星标，存档列表星标常显。
	public static final ConfigBoolean FAVORITE_SHOW_STARS = new ConfigBoolean(
		"favoriteShowStars", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏星位置：配置行右侧 / 行首左侧。
	public static final ConfigOptionList FAVORITE_STAR_POSITION = new ConfigOptionList(
		"favoriteStarPosition", FavoriteStarPosition.RIGHT).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏置顶：收藏的配置分组在当前标签内置顶。
	public static final ConfigBoolean FAVORITE_PIN = new ConfigBoolean(
		"favoritePin", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 来源跳转：收藏标签内点击配置名称跳回原标签并定位。
	public static final ConfigBoolean FAVORITE_SOURCE_JUMP = new ConfigBoolean(
		"favoriteSourceJump", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 存档列表收藏：关闭后隐藏存档行星标、取消置顶与删除保护。
	public static final ConfigBoolean FAVORITE_WORLDS = new ConfigBoolean(
		"favoriteWorlds", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 背包物品收藏：Ctrl+右键背包内的物品收藏，收藏星显示在物品左上角。
	public static final ConfigBoolean FAVORITE_ITEMS = new ConfigBoolean(
		"favoriteItems", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 锁定被收藏的物品：不能移动/拿起/丢弃，也不会被界面的清除操作移除。
	public static final ConfigBoolean FAVORITE_ITEM_LOCK = new ConfigBoolean(
		"favoriteItemLock", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 死亡保留：空槽显示变暗的物品虚影，重新捡起同种物品时自动归位。
	public static final ConfigBoolean FAVORITE_ITEM_DEATH_RETURN = new ConfigBoolean(
		"favoriteItemDeathReturn", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏页搜索全部配置：收藏标签输入关键词时搜索所有配置项，已收藏项优先。
	public static final ConfigBoolean FAVORITE_GLOBAL_SEARCH = new ConfigBoolean(
		"favoriteGlobalSearch", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 收藏包含子项：收藏父项时，它的全部子项也显示在收藏标签中。
	public static final ConfigBoolean FAVORITE_INCLUDE_CHILDREN = new ConfigBoolean(
		"favoriteIncludeChildren", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigHotkey OPEN_CONFIG_GUI = new ConfigHotkey(
		"openConfigGui", "G,C", ConfigOptionKeys.OPEN_CONFIG_GUI_SETTINGS).apply(ConfigOptionKeys.GENERAL_KEY);

	// 直接打开「收藏」标签的快捷键。
	public static final ConfigHotkey OPEN_FAVORITES_GUI = new ConfigHotkey(
		"openFavoritesGui", "", ConfigOptionKeys.OPEN_CONFIG_GUI_SETTINGS).apply(ConfigOptionKeys.GENERAL_KEY);

	// 滚动列表记忆：关闭界面时记住滚动位置，下次打开回到该位置。
	public static final ConfigBoolean SCROLL_LIST_MEMORY = new ConfigBoolean(
		"scrollListMemory", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean SCROLL_LIST_MEMORY_PERSIST = new ConfigBoolean(
		"scrollListMemoryPersist", false).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean MALILIB_SCROLL_MEMORY = new ConfigBoolean(
		"malilibScrollMemory", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean MOD_MENU_SCROLL_MEMORY = new ConfigBoolean(
		"modMenuScrollMemory", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 配置界面搜索：命中的关键词在条目名称与配置键上高亮。
	public static final ConfigBoolean SEARCH_HIGHLIGHT = new ConfigBoolean(
		"searchHighlight", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 搜索命中的文字颜色。
	public static final ConfigOptionList SEARCH_HIGHLIGHT_COLOR = new ConfigOptionList(
		"searchHighlightColor", SearchHighlightColor.GOLD).apply(ConfigOptionKeys.GENERAL_KEY);

	// 平滑滚动：配置界面列表、创造物品栏、聊天栏与 Mod Menu 列表共用总开关。
	public static final ConfigBoolean SMOOTH_SCROLL = new ConfigBoolean(
		"smoothScroll", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 子开关：按界面分别启用。
	public static final ConfigBoolean SMOOTH_SCROLL_CONFIG_LIST = new ConfigBoolean(
		"smoothScrollConfigList", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean SMOOTH_SCROLL_CREATIVE = new ConfigBoolean(
		"smoothScrollCreative", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean SMOOTH_SCROLL_CHAT = new ConfigBoolean(
		"smoothScrollChat", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean SMOOTH_SCROLL_MOD_MENU = new ConfigBoolean(
		"smoothScrollModMenu", true).apply(ConfigOptionKeys.GENERAL_KEY);

	public static final ConfigBoolean SMOOTH_SCROLL_ADVANCEMENTS = new ConfigBoolean(
		"smoothScrollAdvancements", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 平滑时长（毫秒）：越大越柔和、越小越跟手。
	public static final ConfigInteger SMOOTH_SCROLL_DURATION = new ConfigInteger(
		"smoothScrollDuration", TweakifyModConfig.DEFAULT_SMOOTH_SCROLL_DURATION,
		TweakifyModConfig.MIN_SMOOTH_SCROLL_DURATION,
		TweakifyModConfig.MAX_SMOOTH_SCROLL_DURATION).apply(ConfigOptionKeys.GENERAL_KEY);

	// 日志清理：启动时把 logs 目录的旧日志归档清理到指定数量。
	public static final ConfigBooleanHotkeyed LOG_CLEANUP = new ConfigBooleanHotkeyed(
		"logCleanup", false, "", ConfigOptionKeys.TOGGLE_HOTKEY_SETTINGS).apply(ConfigOptionKeys.GENERAL_KEY);

	// 保留的最新日志归档数量（0 ~ 100，0 = 删除全部归档），使用滑条调节。
	public static final ConfigInteger LOG_CLEANUP_KEEP_COUNT = new ConfigInteger(
		"logCleanupKeepCount", TweakifyModConfig.DEFAULT_LOG_CLEANUP_KEEP_COUNT,
		TweakifyModConfig.MIN_LOG_CLEANUP_KEEP_COUNT,
		TweakifyModConfig.MAX_LOG_CLEANUP_KEEP_COUNT, true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 启动时自动执行一次清理。
	public static final ConfigBoolean LOG_CLEANUP_ON_STARTUP = new ConfigBoolean(
		"logCleanupOnStartup", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 仅界面操作项：立刻清理一次，不写入配置（与档案编辑器同一种接线方式）。
	public static final ConfigBoolean LOG_CLEANUP_NOW = new ConfigBoolean(
		"logCleanupNow", false).apply(ConfigOptionKeys.GENERAL_KEY);

	// 启动时间：加载完成后显示本次启动耗时。
	public static final ConfigBoolean STARTUP_TIME = new ConfigBoolean(
		"startupTime", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 同时把启动耗时写入日志。
	public static final ConfigBoolean STARTUP_TIME_LOG = new ConfigBoolean(
		"startupTimeLog", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 快速滚动：按住 Shift 滚动时放大滚轮增量。
	public static final ConfigBoolean FAST_SCROLL = new ConfigBoolean(
		"fastScroll", false).apply(ConfigOptionKeys.GENERAL_KEY);

	// 快速滚动的倍率（2 ~ 10），使用滑条调节。
	public static final ConfigInteger FAST_SCROLL_MULTIPLIER = new ConfigInteger(
		"fastScrollMultiplier", TweakifyModConfig.DEFAULT_FAST_SCROLL_MULTIPLIER,
		TweakifyModConfig.MIN_FAST_SCROLL_MULTIPLIER,
		TweakifyModConfig.MAX_FAST_SCROLL_MULTIPLIER, true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 更好的条目选择器：字符串列表的 ID 行提供图标与图形选择器。
	public static final ConfigBoolean BETTER_REGISTRY_PICKER = new ConfigBoolean(
		"betterRegistryPicker", true).apply(ConfigOptionKeys.GENERAL_KEY);

	// 可拖动资源包：资源包选择界面的两个列表都支持按住条目拖动排序。
	public static final ConfigBoolean DRAGGABLE_RESOURCE_PACKS = new ConfigBoolean(
		"draggableResourcePacks", true).apply(ConfigOptionKeys.GENERAL_KEY);
}
