package com.gtzc.tweakify.client.state;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Jade 兼容的 TAB 列表几何：与原版 PlayerTabOverlay 的布局公式对齐，
 * 并验证页眉/页脚折行缓存只在输入变化时重新测量。
 */
class JadeTabListCompatTest {
	@Test
	void capsListedPlayersAtVanillaEightyLimit() {
		assertEquals(0, JadeTabListCompat.cappedPlayerCount(-3));
		assertEquals(0, JadeTabListCompat.cappedPlayerCount(0));
		assertEquals(1, JadeTabListCompat.cappedPlayerCount(1));
		assertEquals(80, JadeTabListCompat.cappedPlayerCount(80));
		assertEquals(80, JadeTabListCompat.cappedPlayerCount(81));
		assertEquals(80, JadeTabListCompat.cappedPlayerCount(500));
	}

	@Test
	void headerFooterWrapWidthUsesVanillaGuiWidthMinusFifty() {
		assertEquals(200, JadeTabListCompat.headerFooterWrapWidth(250));
		assertEquals(430, JadeTabListCompat.headerFooterWrapWidth(480));
		assertEquals(910, JadeTabListCompat.headerFooterWrapWidth(960));
	}

	@Test
	void tabListBottomMatchesVanillaRowAndColumnLayout() {
		int absent = JadeTabListCompat.ABSENT_TEXT_LINES;
		assertEquals(0, JadeTabListCompat.tabListBottom(0, absent, absent));
		// 单列 1 行：顶部 10 + 1 * 9。
		assertEquals(19, JadeTabListCompat.tabListBottom(1, absent, absent));
		// 20 人单列 20 行。
		assertEquals(190, JadeTabListCompat.tabListBottom(20, absent, absent));
		// 21 人：2 列 11 行。
		assertEquals(109, JadeTabListCompat.tabListBottom(21, absent, absent));
		// 80 人：4 列 20 行，高度与单列满行一致；超过 80 人由纯几何函数内部截断。
		assertEquals(190, JadeTabListCompat.tabListBottom(80, absent, absent));
		assertEquals(190, JadeTabListCompat.tabListBottom(120, absent, absent));
	}

	@Test
	void headerAndFooterAddWrappedLineHeights() {
		int absent = JadeTabListCompat.ABSENT_TEXT_LINES;
		int base = JadeTabListCompat.tabListBottom(3, absent, absent);
		// 每行 9 像素，块与列表之间另加 1 像素分隔。
		assertEquals(base + 19, JadeTabListCompat.tabListBottom(3, 2, absent));
		assertEquals(base + 28, JadeTabListCompat.tabListBottom(3, absent, 3));
		assertEquals(base + 19 + 28, JadeTabListCompat.tabListBottom(3, 2, 3));
		// 非 null 但折行 0 行（如空字符串）：原版仍计入 1 像素分隔高度。
		assertEquals(base + 1, JadeTabListCompat.tabListBottom(3, 0, absent));
		assertEquals(base + 1, JadeTabListCompat.tabListBottom(3, absent, 0));
		assertEquals(base + 2, JadeTabListCompat.tabListBottom(3, 0, 0));
	}

	@Test
	void lineCountCacheReusesMeasurementUntilInputChanges() {
		JadeTabListCompat.LineCountCache cache = new JadeTabListCompat.LineCountCache();
		Component header = Component.literal("header");
		Component other = Component.literal("other");
		AtomicInteger calls = new AtomicInteger();
		BiFunction<Component, Integer, Integer> measurer = (text, width) -> {
			calls.incrementAndGet();
			return width / 100;
		};
		Object font = new Object();
		Object language = new Object();

		assertEquals(9, cache.lineCount(font, language, header, 900, measurer));
		assertEquals(1, calls.get());
		assertEquals(9, cache.lineCount(font, language, header, 900, measurer));
		assertEquals(1, calls.get(), "cache hit must not re-measure");

		// 宽度、字体、Language、组件任一变化都重新测量。
		assertEquals(7, cache.lineCount(font, language, header, 700, measurer));
		assertEquals(2, calls.get());
		assertEquals(7, cache.lineCount(new Object(), language, header, 700, measurer));
		assertEquals(3, calls.get());
		assertEquals(7, cache.lineCount(font, new Object(), header, 700, measurer));
		assertEquals(4, calls.get());
		assertEquals(7, cache.lineCount(font, language, other, 700, measurer));
		assertEquals(5, calls.get());

		// clear 后同一输入重新测量。
		cache.clear();
		assertEquals(9, cache.lineCount(font, language, header, 900, measurer));
		assertEquals(6, calls.get());
		assertEquals(9, cache.lineCount(font, language, header, 900, measurer));
		assertEquals(6, calls.get());

		// null 组件不测量、返回哨兵并清空旧缓存；随后同一输入重新测量一次。
		assertEquals(JadeTabListCompat.ABSENT_TEXT_LINES,
			cache.lineCount(font, language, null, 900, measurer));
		assertEquals(6, calls.get());
		assertEquals(9, cache.lineCount(font, language, header, 900, measurer));
		assertEquals(7, calls.get());
	}
}
