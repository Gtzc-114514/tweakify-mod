package com.gtzc.tweakify.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 通用分区：界面语言、打开配置界面的快捷键、标签与滚动列表记忆，
 * 以及配置列表的搜索高亮与平滑滚动。
 *
 * <p>这些开关不影响游戏行为，只作用于配置界面本身；
 * 语言覆盖与滚动记忆由客户端状态类读取，界面交互项由列表控件读取。
 */
public final class GeneralConfig extends ConfigSection {
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-config");

	// 已登记字段级校验器的字段名：language 需要回退到支持的语言，标签回退需要合法代码，平滑时长需要夹紧范围。
	private static final List<String> SANITIZED_FIELDS =
		List.of("language", "rememberSelectedTabFallback", "smoothScrollDuration",
			"favoriteStarStyle", "favoriteStarPosition", "favoriteStarSize", "favoriteStarColor",
			"favoriteEmptyStarColor", "searchHighlightColor", "logCleanupKeepCount",
			"fastScrollMultiplier");

	// 模组界面语言代码（zh_cn / en_us / ru_ru / fr_fr）；跟随系统语言时忽略。
	public volatile String language = "zh_cn";

	// 跟随系统语言：开启时使用游戏当前语言，忽略 language 设置。
	public volatile boolean followSystemLanguage = true;

	// 滚动列表记忆：关闭界面时记住列表滚动位置，下次打开直接回到该位置。
	public volatile boolean scrollListMemory = true;

	// 跨重启记忆：把位置写入配置文件，下次启动仍生效。
	public volatile boolean scrollListMemoryPersist = false;

	// 子开关：记忆 MaLiLib 配置界面的滚动位置。
	public volatile boolean malilibScrollMemory = true;

	// 子开关：记忆 Mod Menu 模组列表的滚动位置。
	public volatile boolean modMenuScrollMemory = true;

	// 配置界面搜索：命中的关键词在条目名称与英文配置键上高亮显示。
	public volatile boolean searchHighlight = true;

	// 搜索高亮颜色：gold / yellow / green / aqua / red / white。
	public volatile String searchHighlightColor = TweakifyModConfig.DEFAULT_SEARCH_HIGHLIGHT_COLOR;

	// 平滑滚动：配置界面列表、创造物品栏、聊天栏与 Mod Menu 列表共用总开关。
	public volatile boolean smoothScroll = true;

	// 子开关：按界面分别启用平滑滚动。
	public volatile boolean smoothScrollConfigList = true;
	public volatile boolean smoothScrollCreative = true;
	public volatile boolean smoothScrollChat = true;
	public volatile boolean smoothScrollModMenu = true;
	public volatile boolean smoothScrollAdvancements = true;

	// 平滑时长（毫秒，30 ~ 400）：越大越柔和、越小越跟手。
	public volatile int smoothScrollDuration = TweakifyModConfig.DEFAULT_SMOOTH_SCROLL_DURATION;

	// 快速滚动：按住 Shift 滚动时把滚轮增量放大，快速翻过长列表。
	public volatile boolean fastScroll = false;

	// 快速滚动的倍率（2 ~ 10，默认 4）。
	public volatile int fastScrollMultiplier = TweakifyModConfig.DEFAULT_FAST_SCROLL_MULTIPLIER;

	// 标签记忆：记住上次选择的分类标签，下次打开配置界面直接停在该标签。
	public volatile boolean rememberSelectedTab = false;

	// 未记忆（关闭标签记忆或首次打开）时停在哪个标签。
	public volatile String rememberSelectedTabFallback = TweakifyModConfig.CONFIG_TAB_ALL;

	// 收藏系统总开关：关闭后隐藏配置行与存档列表的收藏星，收藏标签不再显示内容。
	public volatile boolean favoriteSystem = true;

	// 收藏星样式：控件界面与存档列表右侧/左侧星标的皮肤（star / star_texture / nether_star）。
	// 默认使用星形纹理，保持原有像素星外观；文字星形才参与颜色配置。
	public volatile String favoriteStarStyle = TweakifyModConfig.DEFAULT_FAVORITE_STAR_STYLE;

	// 收藏星尺寸（像素）：文字星形按此尺寸缩放，下界之星纹理同比缩放。
	public volatile int favoriteStarSize = TweakifyModConfig.DEFAULT_FAVORITE_STAR_SIZE;

	// 已收藏星的颜色（#AARRGGBB）：仅文字星形（star）样式使用。
	public volatile String favoriteStarColor = TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR;

	// 未收藏星的颜色（#AARRGGBB）：仅文字星形（star）样式使用。
	public volatile String favoriteEmptyStarColor = TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR;

	// 显示配置行收藏星标：关闭后只隐藏配置行上的星标，存档列表星标常显，收藏数据保留。
	public volatile boolean favoriteShowStars = true;

	// 收藏星位置：right 贴在配置行控件右侧 / left 放在行首（标签整体右移）。
	public volatile String favoriteStarPosition = TweakifyModConfig.DEFAULT_FAVORITE_STAR_POSITION;

	// 收藏置顶：收藏的配置分组在当前标签内置顶，父子项按组移动。
	public volatile boolean favoritePin = true;

	// 来源跳转：在收藏标签点击配置名称时跳回它原本的标签页并定位到该行。
	public volatile boolean favoriteSourceJump = true;

	// 存档列表收藏：关闭后隐藏存档行收藏星，同时取消置顶与删除保护；收藏数据保留。
	public volatile boolean favoriteWorlds = true;

	// 背包物品收藏：Ctrl+右键背包内的物品收藏，收藏星显示在物品左上角。
	public volatile boolean favoriteItems = true;

	// 锁定被收藏的物品：被收藏槽位不能移动/拿起/丢弃，也不会被界面的清除操作移除。
	public volatile boolean favoriteItemLock = true;

	// 死亡保留：收藏物品死亡后槽位显示变暗的物品虚影，重新捡起同种物品时自动归位。
	public volatile boolean favoriteItemDeathReturn = true;

	// 收藏页搜索全部配置：收藏标签输入关键词时搜索所有配置项（已收藏项优先），
	// 清空搜索后恢复收藏快照。
	public volatile boolean favoriteGlobalSearch = true;

	// 收藏包含子项：收藏父项时，它的全部子项也出现在收藏标签中。
	public volatile boolean favoriteIncludeChildren = true;

	// 打开配置界面的快捷键，默认 G + C。
	public volatile String hotkeyOpenConfigGui = "G,C";

	// 直接打开「收藏」标签的快捷键，默认未绑定。
	public volatile String hotkeyOpenFavoritesGui = "";

	// 收藏系统总开关的切换快捷键，默认未绑定。
	public volatile String hotkeyFavoriteSystem = "";

	// 日志清理：启动时把 logs 目录里的旧日志归档清理到指定数量，latest.log 永不删除。
	public volatile boolean logCleanup = false;

	// 日志清理的切换快捷键。
	public volatile String hotkeyLogCleanup = "";

	// 保留的最新日志归档数量（0 ~ 100）；0 表示删除全部归档。
	public volatile int logCleanupKeepCount = TweakifyModConfig.DEFAULT_LOG_CLEANUP_KEEP_COUNT;

	// 启动时自动执行一次清理；关闭时仍可用“立刻清理”按钮手动触发。
	public volatile boolean logCleanupOnStartup = true;

	// 启动时间：加载完成后显示本次启动耗时（每次进程只显示一次，不改变游戏行为）。
	public volatile boolean startupTime = true;

	// 同时把启动耗时写入模组日志，便于排查启动变慢的原因。
	public volatile boolean startupTimeLog = true;

	// 更好的条目选择器：字符串列表的 ID 输入行提供图标与图形选择器。
	// 关闭后恢复原版编辑界面（Tab 补全与有效性提示保留）。
	public volatile boolean betterRegistryPicker = true;

	// 可拖动资源包：资源包选择界面的两个列表都支持按住条目拖动排序，
	// 拖到行上松开即可插入；搜索过滤时落点按可见行换算为模型下标。
	public volatile boolean draggableResourcePacks = true;

	GeneralConfig() {
		// 启动期校验：新增枚举/数值字段忘记登记校验器时直接失败。
		assertSanitizerCoverage(SANITIZED_FIELDS);
	}

	@Override
	boolean sanitize() {
		boolean changed = sanitizeLanguage();
		changed |= sanitizeTabFallback();
		changed |= sanitizeSmoothScrollDuration();
		changed |= sanitizeFavoriteStarStyle();
		changed |= sanitizeFavoriteStarPosition();
		changed |= sanitizeFavoriteStarSize();
		changed |= sanitizeFavoriteColors();
		changed |= sanitizeSearchHighlightColor();
		changed |= sanitizeLogCleanupKeepCount();
		changed |= sanitizeFastScrollMultiplier();
		return changed;
	}

	@Override
	List<String> sanitizedFieldNames() {
		return SANITIZED_FIELDS;
	}

	// 修正不合法的语言代码，回退到默认的中文。
	private boolean sanitizeLanguage() {
		if (TweakifyModConfig.isSupportedValue(TweakifyModConfig.SUPPORTED_LANGUAGES, language)) {
			return false;
		}
		LOGGER.warn("Ignoring unsupported language in config: {}", language);
		language = "zh_cn";
		return true;
	}

	// 修正不合法的默认标签代码，回退到“全部”。
	private boolean sanitizeTabFallback() {
		if (TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_CONFIG_TABS, rememberSelectedTabFallback)) {
			return false;
		}
		LOGGER.warn("Ignoring unsupported config tab fallback: {}", rememberSelectedTabFallback);
		rememberSelectedTabFallback = TweakifyModConfig.CONFIG_TAB_ALL;
		return true;
	}

	// 收藏星样式只接受两种登记值，未知代码回退到自绘星形。
	private boolean sanitizeFavoriteStarStyle() {
		if (TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_FAVORITE_STAR_STYLES, favoriteStarStyle)) {
			return false;
		}
		LOGGER.warn("Ignoring unsupported favorite star style: {}", favoriteStarStyle);
		favoriteStarStyle = TweakifyModConfig.DEFAULT_FAVORITE_STAR_STYLE;
		return true;
	}

	// 收藏星位置只接受两种登记值，未知代码回退到右侧。
	private boolean sanitizeFavoriteStarPosition() {
		if (TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_FAVORITE_STAR_POSITIONS, favoriteStarPosition)) {
			return false;
		}
		LOGGER.warn("Ignoring unsupported favorite star position: {}", favoriteStarPosition);
		favoriteStarPosition = TweakifyModConfig.DEFAULT_FAVORITE_STAR_POSITION;
		return true;
	}

	// 收藏星尺寸夹到 12 ~ 22 像素。
	private boolean sanitizeFavoriteStarSize() {
		int clamped = Math.max(TweakifyModConfig.MIN_FAVORITE_STAR_SIZE,
			Math.min(TweakifyModConfig.MAX_FAVORITE_STAR_SIZE, favoriteStarSize));
		if (clamped == favoriteStarSize) {
			return false;
		}
		LOGGER.warn("Clamping favoriteStarSize from {} to {}", favoriteStarSize, clamped);
		favoriteStarSize = clamped;
		return true;
	}

	// 收藏星颜色只接受 #RRGGBB / #AARRGGBB，非法值回退到默认颜色。
	private boolean sanitizeFavoriteColors() {
		boolean changed = false;
		String starColor = TweakifyModConfig.normalizeArgbColor(
			favoriteStarColor, TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR);
		if (!starColor.equals(favoriteStarColor)) {
			LOGGER.warn("Normalizing favoriteStarColor from {} to {}", favoriteStarColor, starColor);
			favoriteStarColor = starColor;
			changed = true;
		}
		String emptyColor = TweakifyModConfig.normalizeArgbColor(
			favoriteEmptyStarColor, TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR);
		if (!emptyColor.equals(favoriteEmptyStarColor)) {
			LOGGER.warn("Normalizing favoriteEmptyStarColor from {} to {}",
				favoriteEmptyStarColor, emptyColor);
			favoriteEmptyStarColor = emptyColor;
			changed = true;
		}
		return changed;
	}

	// 搜索高亮颜色只接受登记值，未知代码回退到金色。
	private boolean sanitizeSearchHighlightColor() {
		if (TweakifyModConfig.isSupportedValue(
			TweakifyModConfig.SUPPORTED_SEARCH_HIGHLIGHT_COLORS, searchHighlightColor)) {
			return false;
		}
		LOGGER.warn("Ignoring unsupported search highlight color: {}", searchHighlightColor);
		searchHighlightColor = TweakifyModConfig.DEFAULT_SEARCH_HIGHLIGHT_COLOR;
		return true;
	}

	// 平滑时长夹到 30 ~ 400 毫秒：手工编辑或迁移写坏时回退到合法范围。
	private boolean sanitizeSmoothScrollDuration() {
		int clamped = Math.max(TweakifyModConfig.MIN_SMOOTH_SCROLL_DURATION,
			Math.min(TweakifyModConfig.MAX_SMOOTH_SCROLL_DURATION, smoothScrollDuration));
		if (clamped == smoothScrollDuration) {
			return false;
		}
		LOGGER.warn("Clamping smoothScrollDuration from {} to {}", smoothScrollDuration, clamped);
		smoothScrollDuration = clamped;
		return true;
	}

	// 保留日志数量夹到 0 ~ 100：0 表示删除全部归档，不删除 latest.log。
	private boolean sanitizeLogCleanupKeepCount() {
		int clamped = Math.max(TweakifyModConfig.MIN_LOG_CLEANUP_KEEP_COUNT,
			Math.min(TweakifyModConfig.MAX_LOG_CLEANUP_KEEP_COUNT, logCleanupKeepCount));
		if (clamped == logCleanupKeepCount) {
			return false;
		}
		LOGGER.warn("Clamping logCleanupKeepCount from {} to {}", logCleanupKeepCount, clamped);
		logCleanupKeepCount = clamped;
		return true;
	}

	// 快速滚动倍率夹到 2 ~ 10：手工改坏时回退到合法范围。
	private boolean sanitizeFastScrollMultiplier() {
		int clamped = Math.max(TweakifyModConfig.MIN_FAST_SCROLL_MULTIPLIER,
			Math.min(TweakifyModConfig.MAX_FAST_SCROLL_MULTIPLIER, fastScrollMultiplier));
		if (clamped == fastScrollMultiplier) {
			return false;
		}
		LOGGER.warn("Clamping fastScrollMultiplier from {} to {}", fastScrollMultiplier, clamped);
		fastScrollMultiplier = clamped;
		return true;
	}
}
