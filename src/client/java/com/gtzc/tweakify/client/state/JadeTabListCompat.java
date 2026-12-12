package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.mixin.PlayerTabOverlayAccessor;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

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
	// 页眉/页脚折行宽度与原版一致。
	private static final int HEADER_FOOTER_WIDTH = 200;
	// 信息框与列表底部之间的最小呼吸空间（用户配置值之前的基础间距）。
	private static final float BASE_GAP = 2.0f;

	private JadeTabListCompat() {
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
	// 页眉/页脚按实际折行数计入（空字符串也占一行，null 不占高度）。
	public static int tabListBottom() {
		Minecraft client = Minecraft.getInstance();
		int count = onlinePlayerCount(client);
		if (count <= 0) {
			return 0;
		}
		int columns = Math.max(1, (count + ROWS_PER_COLUMN - 1) / ROWS_PER_COLUMN);
		int rows = Math.min(ROWS_PER_COLUMN, (count + columns - 1) / columns);
		int height = TOP_HEIGHT + rows * ROW_HEIGHT;
		if (client.gui == null) {
			return height;
		}
		PlayerTabOverlay tabList = client.gui.hud.getTabList();
		if (tabList != null) {
			PlayerTabOverlayAccessor accessor = (PlayerTabOverlayAccessor) tabList;
			height += textHeight(client, accessor.tweakify$header());
			height += textHeight(client, accessor.tweakify$footer());
		}
		return height;
	}

	private static int textHeight(Minecraft client, Component text) {
		if (text == null) {
			return 0;
		}
		return client.font.split(text, HEADER_FOOTER_WIDTH).size() * ROW_HEIGHT + 1;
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
		return connection.getListedOnlinePlayers().size();
	}
}
