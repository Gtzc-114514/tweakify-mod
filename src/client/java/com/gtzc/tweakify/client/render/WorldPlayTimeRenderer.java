package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.WorldPlayTime;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 存档条目右上角的游玩时长文本：只读 {@link WorldPlayTime} 缓存，
 * 不在渲染帧内做任何文件 IO。
 */
public final class WorldPlayTimeRenderer {
	// 与内容区右边界、顶部各留的间距，避免压到原版文字。
	static final int RIGHT_PAD = 4;
	static final int TOP_PAD = 1;
	// 与原版存档描述文字一致的低对比度灰色。
	static final int TEXT_COLOR = 0xFFA0A0A0;
	// 行文本、宽度与字形序列缓存：存档列表每帧逐行回调，文本只随 tick 数/格式/小数位/语言变化。
	// 语言实例每次客户端资源重载都会替换（含纯字体包），因此也覆盖了字形宽度变化。
	private record TextKey(long ticks, String format, int decimals, int languageIdentity) {
	}

	private record TextValue(String text, int width, FormattedCharSequence visual) {
	}

	private static final Map<TextKey, TextValue> TEXT_CACHE = new HashMap<>();
	// 可见行数有限；超出时整体清空，重建成本很低（每行一次字符串拼接）。
	private static final int MAX_TEXT_CACHE_ENTRIES = 64;
	// 上一次命中的键：同一 tick 内的多帧共用结果，避免每帧新建 TextKey 与哈希查找。
	private static boolean lastKeyValid;
	private static long lastKeyTicks;
	private static String lastKeyFormat;
	private static int lastKeyDecimals;
	private static int lastKeyLanguage;
	private static TextValue lastKeyValue;

	private WorldPlayTimeRenderer() {
	}

	public static void draw(GuiGraphicsExtractor gui, WorldSelectionList.WorldListEntry entry) {
		TweakifyModConfig config = TweakifyMod.config();
		if (!config.functions.savePlayTime) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		long ticks = WorldPlayTime.ticksFor(entry.getLevelSummary());
		String format = config.functions.savePlayTimeFormat;
		int decimals = config.functions.savePlayTimeDecimals;
		int languageIdentity = System.identityHashCode(Language.getInstance());
		TextValue value;
		if (lastKeyValid && ticks == lastKeyTicks && decimals == lastKeyDecimals
			&& languageIdentity == lastKeyLanguage && Objects.equals(format, lastKeyFormat)) {
			value = lastKeyValue;
		} else {
			TextKey key = new TextKey(ticks, format, decimals, languageIdentity);
			value = TEXT_CACHE.get(key);
			if (value == null) {
				String text = WorldPlayTime.displayText(ticks, format);
				value = new TextValue(text, text.isEmpty() ? 0 : font.width(text),
					text.isEmpty() ? null : Language.getInstance().getVisualOrder(FormattedText.of(text)));
				if (TEXT_CACHE.size() >= MAX_TEXT_CACHE_ENTRIES) {
					TEXT_CACHE.clear();
				}
				TEXT_CACHE.put(key, value);
			}
			lastKeyValid = true;
			lastKeyTicks = ticks;
			lastKeyFormat = format;
			lastKeyDecimals = decimals;
			lastKeyLanguage = languageIdentity;
			lastKeyValue = value;
		}
		if (value.text().isEmpty()) {
			return;
		}
		gui.text(font, value.visual(), xForRightAligned(entry.getContentRight(), value.width()),
			entry.getContentY() + TOP_PAD, TEXT_COLOR, false);
	}

	// 右对齐到内容区右边界并留出 RIGHT_PAD；包私有供 render 包的测试断言。
	static int xForRightAligned(int contentRight, int textWidth) {
		return contentRight - textWidth - RIGHT_PAD;
	}
}
