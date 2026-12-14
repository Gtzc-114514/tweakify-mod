package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.mixin.PlayerTabOverlayAccessor;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.function.BiFunction;

/**
 * Jade 与 TAB 列表的布局协调：TAB 列表可见时把 Jade 信息框下移到列表下方。
 *
 * <p>Jade 默认在 TAB 列表可见时直接隐藏信息框（配置项“TAB 列表隐藏”），
 * 这里只负责几何计算；是否保持显示由 Jade 侧的条件 Mixin 决定，
 * 关闭兼容开关时恢复 Jade 自身行为。
 */
public final class JadeTabListCompat {
	// 原版 TAB 列表每列最多 20 行、每行 9 像素；顶部固定 10 像素，页眉/页脚按实际行数另计。
	private static final int ROWS_PER_COLUMN = 20;
	private static final int ROW_HEIGHT = 9;
	private static final int TOP_HEIGHT = 10;
	// 原版 getPlayerInfos() 只取排序后的前 80 人，布局按截断后的人数计算。
	private static final int MAX_LISTED_PLAYERS = 80;
	// 页眉/页脚折行宽度与原版一致：GUI 宽度减去 50 像素。
	private static final int HEADER_FOOTER_HORIZONTAL_MARGIN = 50;
	// 页眉/页脚组件为 null 时的行数哨兵：原版只在组件非 null 时计入高度，
	// 非 null 但折行 0 行（如空字符串）仍加 1 像素分隔。
	static final int ABSENT_TEXT_LINES = -1;
	// 信息框与列表底部之间的最小呼吸空间（用户配置值之前的基础间距）。
	private static final float BASE_GAP = 2.0f;
	// 页眉/页脚折行数缓存：渲染帧只比较引用，不在每帧调用 font.split 分配列表。
	private static final LineCountCache HEADER_LINE_CACHE = new LineCountCache();
	private static final LineCountCache FOOTER_LINE_CACHE = new LineCountCache();

	private JadeTabListCompat() {
	}

	// 断线时释放缓存对上一会话页眉/页脚组件与字体的引用。
	public static void reset() {
		HEADER_LINE_CACHE.clear();
		FOOTER_LINE_CACHE.clear();
	}

	// 兼容开关：关闭时完全不介入 Jade 的 TAB 列表行为与位置。
	public static boolean enabled() {
		return TweakifyMod.config().compat.jadeTabListCompat;
	}

	// Jade 是否应忽略自身的“TAB 列表隐藏”判断（保持同时显示）。
	public static boolean keepVisibleWhenTabListShown() {
		return enabled() && tabListVisible();
	}

	// 渲染时的纵向偏移：信息框顶部低于 TAB 列表底部时保持原位，否则下移到列表下方。
	public static float shiftOverlayY(float originalY) {
		if (!enabled() || !tabListVisible()) {
			return originalY;
		}
		return Math.max(originalY, tabListBottom() + gap());
	}

	// TAB 列表当前是否真的在屏幕上：空列表（无在线玩家）不视为可见。
	public static boolean tabListVisible() {
		Minecraft client = Minecraft.getInstance();
		if (client.gui == null || client.getConnection() == null || client.level == null) {
			return false;
		}
		PlayerTabOverlay tabList = client.gui.hud.getTabList();
		if (tabList == null) {
			return false;
		}
		return ((PlayerTabOverlayAccessor) tabList).tweakify$visible() && onlinePlayerCount(client) > 0;
	}

	// TAB 列表底部的 GUI 坐标：列数与行数按原版规则由在线玩家数推出，
	// 页眉/页脚按原版折行宽度计入（null 不占高度；非 null 即使空串也占 1 像素分隔）。
	public static int tabListBottom() {
		Minecraft client = Minecraft.getInstance();
		int count = onlinePlayerCount(client);
		if (count <= 0) {
			return 0;
		}
		int wrapWidth = headerFooterWrapWidth(client.getWindow().getGuiScaledWidth());
		Language language = Language.getInstance();
		int headerLines = ABSENT_TEXT_LINES;
		int footerLines = ABSENT_TEXT_LINES;
		if (client.gui != null) {
			PlayerTabOverlay tabList = client.gui.hud.getTabList();
			if (tabList != null) {
				PlayerTabOverlayAccessor accessor = (PlayerTabOverlayAccessor) tabList;
				headerLines = HEADER_LINE_CACHE.lineCount(client.font, language,
					accessor.tweakify$header(), wrapWidth);
				footerLines = FOOTER_LINE_CACHE.lineCount(client.font, language,
					accessor.tweakify$footer(), wrapWidth);
			}
		}
		return tabListBottom(count, headerLines, footerLines);
	}

	// 原版页眉/页脚折行宽度：GUI 宽度减 50，不能写死 200 像素。
	static int headerFooterWrapWidth(int guiWidth) {
		return guiWidth - HEADER_FOOTER_HORIZONTAL_MARGIN;
	}

	// 原版 getPlayerInfos() 只渲染排序后的前 80 人：超过时行列数仍按 80 计算。
	static int cappedPlayerCount(int listedPlayers) {
		return Math.max(0, Math.min(MAX_LISTED_PLAYERS, listedPlayers));
	}

	// 纯几何：与原版 PlayerTabOverlay 的 TAB 列表高度公式一致。
	// 页眉/页脚行数由 font.split(text, guiWidth - 50) 得出；ABSENT_TEXT_LINES(-1) 表示
	// 组件为 null 不占高度，>= 0 表示组件非 null（原版仍计入 lines * 9 + 1，0 行时也有 1 像素）。
	static int tabListBottom(int listedPlayers, int headerLines, int footerLines) {
		int count = cappedPlayerCount(listedPlayers);
		if (count <= 0) {
			return 0;
		}
		int columns = Math.max(1, (count + ROWS_PER_COLUMN - 1) / ROWS_PER_COLUMN);
		int rows = Math.min(ROWS_PER_COLUMN, (count + columns - 1) / columns);
		int height = TOP_HEIGHT + rows * ROW_HEIGHT;
		if (headerLines >= 0) {
			height += headerLines * ROW_HEIGHT + 1;
		}
		if (footerLines >= 0) {
			height += footerLines * ROW_HEIGHT + 1;
		}
		return height;
	}

	private static float gap() {
		TweakifyModConfig config = TweakifyMod.config();
		int configured = Math.max(TweakifyModConfig.MIN_JADE_TAB_LIST_GAP,
			Math.min(TweakifyModConfig.MAX_JADE_TAB_LIST_GAP, config.compat.jadeTabListGap));
		return BASE_GAP + configured;
	}

	private static int onlinePlayerCount(Minecraft client) {
		ClientPacketListener connection = client.getConnection();
		if (connection == null) {
			return 0;
		}
		return cappedPlayerCount(connection.getListedOnlinePlayers().size());
	}

	// 页眉/页脚折行数缓存：按字体、Language（资源/语言重载会换实例）、组件与折行宽度失效。
	// 缓存整体以单个 volatile 不可变记录发布：即使与断线 reset 并发也不会读到撕裂的字段组合。
	static final class LineCountCache {
		private record Entry(Object font, Object language, Component text, int width, int lines) {
			boolean matches(Object font, Object language, Component text, int width) {
				return this.font == font && this.language == language
					&& this.text == text && this.width == width;
			}
		}

		private volatile Entry entry;

		int lineCount(Font font, Language language, Component text, int width) {
			if (text == null) {
				this.entry = null;
				return ABSENT_TEXT_LINES;
			}
			Entry cached = this.entry;
			if (cached != null && cached.matches(font, language, text, width)) {
				return cached.lines();
			}
			int lines = font.split(text, width).size();
			this.entry = new Entry(font, language, text, width, lines);
			return lines;
		}

		// 测试入口：用可计数的测量器验证命中不重复测量与失效条件。
		int lineCount(Object font, Object language, Component text, int width,
					  BiFunction<Component, Integer, Integer> measurer) {
			if (text == null) {
				this.entry = null;
				return ABSENT_TEXT_LINES;
			}
			Entry cached = this.entry;
			if (cached != null && cached.matches(font, language, text, width)) {
				return cached.lines();
			}
			int lines = measurer.apply(text, width);
			this.entry = new Entry(font, language, text, width, lines);
			return lines;
		}

		void clear() {
			this.entry = null;
		}
	}
}
