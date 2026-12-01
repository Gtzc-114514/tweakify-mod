package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * 物品数量数字缩放：只缩放数量文字，不改变物品图标与耐久条。
 *
 * <p>锚点保持在原版右下角（x + 17, y + 9 + 行高），缩放时数字向左上方展开；
 * 文字宽度超过原版右对齐区域时按比例回退，避免盖住左侧格子。100% 时完全交回原版绘制。
 */
public final class ItemCountScale {
	// 原版数量文字从 x+17 右对齐，可用宽度即 17 像素；三位数放大后会越出格子。
	static final float VANILLA_TEXT_WIDTH = 17.0F;
	// 计数字符串缓存：缩放开启后物品栏/创造栏每帧为每个槽位取一次文本，
	// 0 ~ 999 覆盖绝大多数堆叠数量；超出范围才回退到实时转换。
	private static final String[] COUNT_TEXTS = new String[1000];
	// 文字宽度与字形序列缓存：按字体实例整体失效，避免每帧逐槽重复测宽与字符转换。
	private record TextMetrics(int width, FormattedCharSequence visual) {
	}

	private static final Map<String, TextMetrics> TEXT_METRICS = new HashMap<>();
	private static final int MAX_WIDTH_ENTRIES = 256;
	// 资源重载纪元：Minecraft.font 是 final 字段（字体包重载只换 FontSet，不换 Font 实例），
	// 但 Language 实例每次客户端资源重载都会替换，因此用它作为宽度缓存的失效信号。
	private static Object cachedMetricsEpoch;

	private ItemCountScale() {
	}

	// 当前缩放百分比；配置未初始化时按原版 100%。
	public static int currentPercent() {
		TweakifyModConfig config = TweakifyMod.config();
		return config.modified.itemCountScale;
	}

	// 原版只在数量不为 1 或显式提供文本时绘制。
	public static boolean shouldDraw(ItemStack stack, String countText) {
		return stack.getCount() != 1 || countText != null;
	}

	public static String textOf(ItemStack stack, String countText) {
		if (countText != null) {
			return countText;
		}
		int count = stack.getCount();
		if (count >= 0 && count < COUNT_TEXTS.length) {
			String cached = COUNT_TEXTS[count];
			if (cached == null) {
				cached = Integer.toString(count);
				COUNT_TEXTS[count] = cached;
			}
			return cached;
		}
		return Integer.toString(count);
	}

	// 文字度量：按资源重载纪元与文本缓存（仅缩放开启时的热路径使用）。
	private static TextMetrics metrics(Font font, String text) {
		Object epoch = Language.getInstance();
		if (epoch != cachedMetricsEpoch) {
			cachedMetricsEpoch = epoch;
			TEXT_METRICS.clear();
		}
		TextMetrics cached = TEXT_METRICS.get(text);
		if (cached != null) {
			return cached;
		}
		TextMetrics metrics = new TextMetrics(font.width(text),
			FormattedCharSequence.forward(text, Style.EMPTY));
		if (TEXT_METRICS.size() >= MAX_WIDTH_ENTRIES) {
			TEXT_METRICS.clear();
		}
		TEXT_METRICS.put(text, metrics);
		return metrics;
	}

	// 右下角锚点：数字右边界与底边保持原版位置。
	public static float anchorX(int x) {
		return x + 17.0F;
	}

	public static float anchorY(int y, int lineHeight) {
		return y + 9.0F + lineHeight;
	}

	// 根据文字实际宽度限制放大倍数：三位数最多保持原版字号，两位数可放大到约 140%。
	public static float effectiveScale(int percent, int textWidth) {
		float requested = percent / 100.0F;
		if (textWidth <= 0) {
			return requested;
		}
		float maxScale = Math.max(1.0F, VANILLA_TEXT_WIDTH / textWidth);
		return Math.min(requested, maxScale);
	}

	// 返回是否自行绘制；缩放到原版大小（如三位数）时放行原版，保持零差异。
	public static boolean draw(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int percent) {
		TextMetrics metrics = metrics(font, text);
		int textWidth = metrics.width();
		float scale = effectiveScale(percent, textWidth);
		if (Math.abs(scale - 1.0F) < 1.0E-4F) {
			return false;
		}
		graphics.pose().pushMatrix();
		try {
			graphics.pose().translate(anchorX(x), anchorY(y, font.lineHeight));
			graphics.pose().scale(scale);
			graphics.text(font, metrics.visual(), -textWidth, -font.lineHeight, 0xFFFFFFFF, true);
		} finally {
			// 原版绘制可能抛异常：必须恢复矩阵，避免后续整个界面偏移。
			graphics.pose().popMatrix();
		}
		return true;
	}
}
