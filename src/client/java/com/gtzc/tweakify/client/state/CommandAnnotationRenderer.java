package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.FunctionConfig;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 指令注释与指令用途的测量与绘制：样式、缺省空值与布局与参考模组
 * 「指令汉语对照」一致（MIT，Copyright (c) 2026 Meng-Xi-Ya）。
 *
 * <p>当「指令用途」与「指令注释」同时开启时，每行按「指令用途在左、指令注释在右」排列：
 * 双列模式按列对齐，紧凑模式合并为冒号分隔的单行；中文在前时中文列/段先于英文。
 */
public final class CommandAnnotationRenderer {
	// 与参考实现一致：右侧用法列最多占用的宽度。
	private static final int USAGE_COLUMN_WIDTH = 110;
	// 双列布局至少需要保留的列宽，空间不足时回退紧凑单行。
	private static final int MIN_COLUMN_BUDGET = 16;
	// 被裁剪的列低于该宽度时文字与省略号都难以辨认，改为回退紧凑单行。
	private static final int MIN_COLUMN_WIDTH = 8;
	private static final String ELLIPSIS = "…";

	private record Segment(String text, int rgb, boolean italic) {
	}

	static record ColumnSlot(char kind, int x, int width) {
	}

	static record TwoColumnSlots(int englishX, int chineseX) {
	}

	private CommandAnnotationRenderer() {
	}

	// 计算当前补全列表需要的列宽；两个子功能都关闭时返回 null（保持原版宽度）。
	public static CommandAnnotationLayout measure(Font font, List<Suggestion> suggestions, String inputValue,
			int available, FunctionConfig functions) {
		if (!functions.betterCommandHints || suggestions == null || suggestions.isEmpty()) {
			return null;
		}
		boolean usageEnabled = functions.commandUsageHint;
		boolean annotationEnabled = functions.commandAnnotation;
		if (!usageEnabled && !annotationEnabled) {
			return null;
		}
		CommandAnnotationSettings settings = CommandAnnotationSettings.from(functions);
		Map<String, String> customLabels = CommandAnnotationLabels.customLabels(functions.getCommandAnnotationCustomLabels());

		if (annotationEnabled && usageEnabled) {
			return measureCombined(font, suggestions, inputValue, available, settings, customLabels, functions);
		}

		if (annotationEnabled) {
			return measureAnnotation(font, suggestions, inputValue, available, settings, customLabels);
		}

		// 仅指令用途：保留原版建议文本宽度，右侧为用法列预留最多 110 像素。
		int base = 0;
		int usage = 0;
		for (Suggestion suggestion : suggestions) {
			base = Math.max(base, font.width(suggestion.getText()));
			String hint = usageHint(suggestion, inputValue, functions);
			if (hint != null) {
				usage = Math.max(usage, font.width(hint));
			}
		}
		int usageColumn = Math.min(USAGE_COLUMN_WIDTH, usage);
		int total = base + (usageColumn > 0 ? 9 + usageColumn : 0);
		if (available > 0) {
			total = Math.min(total, Math.max(base, available));
		}
		return new CommandAnnotationLayout(0, 0, usageColumn, false, false, false, total);
	}

	private static CommandAnnotationLayout measureAnnotation(Font font, List<Suggestion> suggestions,
			String inputValue, int available, CommandAnnotationSettings settings,
			Map<String, String> customLabels) {
		if (settings.twoColumns() && inputValue.startsWith("/")) {
			int english = 0;
			int chinese = 0;
			for (Suggestion suggestion : suggestions) {
				String original = suggestion.getText();
				String label = CommandAnnotationLabels.translation(original, suggestion.getRange().getStart(),
					inputValue, customLabels);
				english = Math.max(english, font.width(original) + 1);
				if (label != null) {
					chinese = Math.max(chinese, font.width(label) + 1);
				}
			}
			if (chinese > 0) {
				int[] columns = fitTwoColumns(english, chinese, available);
				if (columns != null) {
					return new CommandAnnotationLayout(columns[0], columns[1], 0, true, false, false,
						columns[0] + CommandAnnotationLayout.GAP + columns[1]);
				}
			}
		}
		int total = 0;
		for (Suggestion suggestion : suggestions) {
			String original = suggestion.getText();
			String label = CommandAnnotationLabels.translation(original, suggestion.getRange().getStart(),
				inputValue, customLabels);
			total = Math.max(total,
				font.width(CommandAnnotationLabels.format(original, label, settings.order())) + 2);
		}
		total = clampCompactTotal(total, available);
		return new CommandAnnotationLayout(0, 0, 0, false, false, true, total);
	}

	// 仅注释双列：available <= 0 表示不限制；空间不足时返回 null 回退紧凑单行。
	static int[] fitTwoColumns(int english, int chinese, int available) {
		if (available <= 0) {
			return new int[]{english, chinese};
		}
		int budget = available - CommandAnnotationLayout.GAP;
		if (budget <= MIN_COLUMN_BUDGET) {
			return null;
		}
		if (english + chinese <= budget) {
			return new int[]{english, chinese};
		}
		int left = Math.min(english, budget / 2);
		int right = Math.min(chinese, budget - left);
		left = Math.min(english, budget - right);
		if (tooNarrow(english, left) || tooNarrow(chinese, right)) {
			return null;
		}
		return new int[]{left, right};
	}

	private static boolean tooNarrow(int original, int fitted) {
		return original > 0 && fitted < Math.min(original, MIN_COLUMN_WIDTH);
	}

	private static int clampCompactTotal(int total, int available) {
		if (available > 0) {
			return Math.min(total, Math.max(1, available));
		}
		return total;
	}

	private static CommandAnnotationLayout measureCombined(Font font, List<Suggestion> suggestions,
			String inputValue, int available, CommandAnnotationSettings settings,
			Map<String, String> customLabels, FunctionConfig functions) {
		boolean columns = settings.columnsLayout();
		boolean chineseOnly = settings.showChinese() && !settings.showEnglish();
		int english = 0;
		int chinese = 0;
		int usage = 0;
		int compactTotal = 0;
		int colonWidth = font.width(":");
		for (Suggestion suggestion : suggestions) {
			String original = suggestion.getText();
			String label = settings.showChinese()
				? CommandAnnotationLabels.translation(original, suggestion.getRange().getStart(),
					inputValue, customLabels)
				: null;
			String hint = usageHint(suggestion, inputValue, functions);
			String translatedUsage = null;
			if (hint != null) {
				translatedUsage = translateUsage(hint);
				if (translatedUsage.isEmpty()) {
					translatedUsage = null;
				} else {
					usage = Math.max(usage, font.width(translatedUsage) + 1);
				}
			}
			if (chineseOnly) {
				String annotation = label != null ? label : original;
				chinese = Math.max(chinese, font.width(annotation) + 1);
			} else {
				english = Math.max(english, font.width(original) + 1);
				if (label != null) {
					chinese = Math.max(chinese, font.width(label) + 1);
				}
			}
			List<Character> kinds = combinedCompactOrder(settings, translatedUsage != null, label != null);
			int lineWidth = 0;
			for (char kind : kinds) {
				String text = switch (kind) {
					case 'E' -> original;
					case 'U' -> translatedUsage;
					case 'Z' -> label != null ? label : original;
					default -> null;
				};
				if (text != null) {
					lineWidth += font.width(text);
				}
			}
			if (kinds.size() > 1) {
				lineWidth += colonWidth * (kinds.size() - 1);
			}
			compactTotal = Math.max(compactTotal, lineWidth + 2);
		}
		if (english == 0 && chinese == 0 && usage == 0 && compactTotal == 0) {
			return null;
		}
		if (!columns) {
			return new CommandAnnotationLayout(0, 0, 0, false, true, true,
				clampCompactTotal(compactTotal, available));
		}
		int[] widths = fitCombinedColumns(english, usage, chinese, available);
		if (widths == null) {
			return new CommandAnnotationLayout(0, 0, 0, false, true, true,
				clampCompactTotal(compactTotal, available));
		}
		english = widths[0];
		usage = widths[1];
		chinese = widths[2];
		int gaps = Math.max(0, countColumns(english, usage, chinese) - 1) * CommandAnnotationLayout.GAP;
		int total = english + usage + chinese + gaps;
		return new CommandAnnotationLayout(english, chinese, usage, false, true, false, total);
	}

	// 同开双列宽度裁剪：先压用途列（尽量保留 16 像素），再压缩英文/中文列；空间过窄或某列被压得过窄时返回 null 回退紧凑。
	static int[] fitCombinedColumns(int english, int usage, int chinese, int available) {
		if (available <= 0) {
			return new int[]{english, usage, chinese};
		}
		int gaps = Math.max(0, countColumns(english, usage, chinese) - 1) * CommandAnnotationLayout.GAP;
		int budget = available - gaps;
		if (budget <= MIN_COLUMN_BUDGET) {
			return null;
		}
		int originalEnglish = english;
		int originalUsage = usage;
		int originalChinese = chinese;
		int sum = english + usage + chinese;
		if (sum > budget) {
			int excess = sum - budget;
			int cutUsage = Math.min(excess, Math.max(0, usage - 16));
			usage -= cutUsage;
			excess -= cutUsage;
			if (excess > 0) {
				int target = Math.max(0, english + chinese - excess);
				int left = Math.min(english, target / 2);
				int right = Math.min(chinese, target - left);
				left = Math.min(english, target - right);
				english = left;
				chinese = right;
			}
			if (english + usage + chinese > budget) {
				usage = Math.min(usage, Math.max(0, budget - english - chinese));
			}
		}
		if (tooNarrow(originalEnglish, english) || tooNarrow(originalUsage, usage)
			|| tooNarrow(originalChinese, chinese)) {
			return null;
		}
		return new int[]{english, usage, chinese};
	}

	private static int countColumns(int english, int usage, int chinese) {
		int columns = 0;
		if (english > 0) {
			columns++;
		}
		if (usage > 0) {
			columns++;
		}
		if (chinese > 0) {
			columns++;
		}
		return columns;
	}

	// 同开紧凑模式的段顺序（E=英文原文，U=指令用途，Z=中文注释/中文模式下的回退原文）。
	static List<Character> combinedCompactOrder(CommandAnnotationSettings settings, boolean hasUsage,
			boolean hasLabel) {
		List<Character> order = new ArrayList<>(3);
		boolean chineseOnly = settings.showChinese() && !settings.showEnglish();
		if (chineseOnly) {
			if (hasUsage) {
				order.add('U');
			}
			order.add('Z');
			return order;
		}
		if (!settings.showChinese()) {
			order.add('E');
			if (hasUsage) {
				order.add('U');
			}
			return order;
		}
		if (settings.chineseFirst()) {
			if (hasUsage) {
				order.add('U');
			}
			if (hasLabel) {
				order.add('Z');
			}
			order.add('E');
			return order;
		}
		order.add('E');
		if (hasUsage) {
			order.add('U');
		}
		if (hasLabel) {
			order.add('Z');
		}
		return order;
	}

	// 同开双列槽位：所有行共用固定列位置，缺少翻译/用途的行也不会让后续列错位。
	static List<ColumnSlot> combinedColumnSlots(CommandAnnotationSettings settings, CommandAnnotationLayout layout) {
		int englishWidth = layout.englishWidth();
		int usageWidth = layout.usageWidth();
		int chineseWidth = layout.chineseWidth();
		boolean chineseOnly = settings.showChinese() && !settings.showEnglish();
		List<Character> kinds = new ArrayList<>(3);
		if (chineseOnly) {
			if (usageWidth > 0) {
				kinds.add('U');
			}
			if (chineseWidth > 0) {
				kinds.add('Z');
			}
		} else if (!settings.showChinese()) {
			if (englishWidth > 0) {
				kinds.add('E');
			}
			if (usageWidth > 0) {
				kinds.add('U');
			}
		} else if (settings.chineseFirst()) {
			if (usageWidth > 0) {
				kinds.add('U');
			}
			if (chineseWidth > 0) {
				kinds.add('Z');
			}
			if (englishWidth > 0) {
				kinds.add('E');
			}
		} else {
			if (englishWidth > 0) {
				kinds.add('E');
			}
			if (usageWidth > 0) {
				kinds.add('U');
			}
			if (chineseWidth > 0) {
				kinds.add('Z');
			}
		}
		List<ColumnSlot> slots = new ArrayList<>(kinds.size());
		int cursor = 0;
		for (char kind : kinds) {
			int width = switch (kind) {
				case 'E' -> englishWidth;
				case 'U' -> usageWidth;
				case 'Z' -> chineseWidth;
				default -> 0;
			};
			slots.add(new ColumnSlot(kind, cursor, width));
			cursor += width + CommandAnnotationLayout.GAP;
		}
		return slots;
	}

	static TwoColumnSlots twoColumnSlots(CommandAnnotationSettings settings, CommandAnnotationLayout layout) {
		if (settings.chineseFirst()) {
			return new TwoColumnSlots(layout.chineseWidth() + CommandAnnotationLayout.GAP, 0);
		}
		return new TwoColumnSlots(0, layout.englishWidth() + CommandAnnotationLayout.GAP);
	}

	// 单行绘制入口：替代原版 graphics.text(font, suggestion.getText(), ...) 调用。
	public static void drawSuggestion(GuiGraphicsExtractor graphics, Font font, Suggestion suggestion,
			String suggestionText, int x, int y, int fallbackColor, boolean selected, String originalContents,
			int rectRight, CommandAnnotationLayout layout, FunctionConfig functions) {
		boolean hintsEnabled = functions.betterCommandHints;
		boolean usageEnabled = hintsEnabled && functions.commandUsageHint;
		boolean annotationEnabled = hintsEnabled && functions.commandAnnotation;
		String usage = usageEnabled ? usageHint(suggestion, originalContents, functions) : null;
		if (annotationEnabled && usage != null) {
			usage = translateUsage(usage);
		}
		if (!annotationEnabled) {
			graphics.text(font, suggestionText, x, y, fallbackColor);
			if (usage != null && !usage.isEmpty()) {
				drawRightAlignedUsage(graphics, font, usage, x, y, selected, rectRight,
					font.width(suggestionText));
			}
			return;
		}
		CommandAnnotationSettings settings = CommandAnnotationSettings.from(functions);
		Map<String, String> customLabels = CommandAnnotationLabels.customLabels(functions.getCommandAnnotationCustomLabels());
		String label = CommandAnnotationLabels.translation(suggestionText, suggestion.getRange().getStart(),
			originalContents, customLabels);
		int maxWidth = Math.max(0, rectRight - x);
		if (layout != null && layout.totalWidth() > 0) {
			maxWidth = Math.min(maxWidth, layout.totalWidth());
		}
		if (layout != null && layout.combined()) {
			if (layout.compact()) {
				drawCombinedCompact(graphics, font, settings, suggestionText, label, usage == null ? "" : usage,
					x, y, fallbackColor, selected, maxWidth);
			} else {
				drawCombinedColumns(graphics, font, settings, suggestionText, label, usage == null ? "" : usage,
					x, y, fallbackColor, selected, layout, maxWidth);
			}
			return;
		}
		if (layout != null && layout.twoColumns()) {
			drawColumns(graphics, font, settings, suggestionText, label, x, y, fallbackColor, selected, layout);
			return;
		}
		drawCompact(graphics, font, settings, suggestionText, label, x, y, fallbackColor, selected, maxWidth);
	}

	private static String usageHint(Suggestion suggestion, String inputValue, FunctionConfig functions) {
		if (functions == null) {
			return null;
		}
		if (!functions.betterCommandHints || !functions.commandUsageHint || suggestion == null) {
			return null;
		}
		String usage = CommandUsageHints.hintFor(suggestion.apply(inputValue), functions.commandUsageHintSubcommands);
		return usage == null || usage.isEmpty() ? null : usage;
	}

	private static String translateUsage(String usage) {
		return CommandAnnotationUsageLabels.translate(usage);
	}

	private static void drawRightAlignedUsage(GuiGraphicsExtractor graphics, Font font, String usage, int x, int y,
			boolean selected, int rectRight, int suggestionWidth) {
		int suggestionRight = x + suggestionWidth;
		int available = rectRight - suggestionRight - 6;
		if (available < 16) {
			return;
		}
		String shown = fit(font, usage, available);
		if (shown.isEmpty()) {
			return;
		}
		int color = selected ? 0xFFC8C8C8 : 0xFF8A8A8A;
		graphics.text(font, shown, rectRight - font.width(shown), y, color);
	}

	private static void drawCompact(GuiGraphicsExtractor graphics, Font font, CommandAnnotationSettings settings,
			String original, String label, int x, int y, int fallbackColor, boolean selected, int maxWidth) {
		int enRgb = settings.englishRgb(selected);
		int zhRgb = settings.chineseRgb(selected);
		List<Segment> segments = new ArrayList<>(2);
		if (label == null || !settings.showChinese()) {
			segments.add(new Segment(original, enRgb, settings.englishItalic()));
		} else if (!settings.showEnglish()) {
			segments.add(new Segment(label, zhRgb, settings.chineseItalic()));
		} else if (settings.chineseFirst()) {
			segments.add(new Segment(label, zhRgb, settings.chineseItalic()));
			segments.add(new Segment(original, enRgb, settings.englishItalic()));
		} else {
			segments.add(new Segment(original, enRgb, settings.englishItalic()));
			segments.add(new Segment(label, zhRgb, settings.chineseItalic()));
		}
		drawSegments(graphics, font, segments, x, y, fallbackColor, maxWidth);
	}

	private static void drawColumns(GuiGraphicsExtractor graphics, Font font, CommandAnnotationSettings settings,
			String original, String label, int x, int y, int fallbackColor, boolean selected,
			CommandAnnotationLayout layout) {
		TwoColumnSlots slots = twoColumnSlots(settings, layout);
		MutableComponent en = styledSegment(fit(font, original, layout.englishWidth()),
			settings.englishRgb(selected), settings.englishItalic());
		graphics.text(font, en, x + slots.englishX(), y, fallbackColor);
		if (label != null) {
			MutableComponent zh = styledSegment(fit(font, label, layout.chineseWidth()),
				settings.chineseRgb(selected), settings.chineseItalic());
			graphics.text(font, zh, x + slots.chineseX(), y, fallbackColor);
		}
	}

	// 同开双列：指令用途固定在中文注释左侧，中文在前时中文列先于英文列。
	private static void drawCombinedColumns(GuiGraphicsExtractor graphics, Font font,
			CommandAnnotationSettings settings, String original, String label, String usage, int x, int y,
			int fallbackColor, boolean selected, CommandAnnotationLayout layout, int maxWidth) {
		List<ColumnSlot> slots = combinedColumnSlots(settings, layout);
		if (slots.isEmpty()) {
			drawCompact(graphics, font, settings, original, label, x, y, fallbackColor, selected, maxWidth);
			return;
		}
		boolean chineseOnly = settings.showChinese() && !settings.showEnglish();
		int usageColor = selected ? 0xFFC8C8C8 : 0xFF8A8A8A;
		for (ColumnSlot slot : slots) {
			int drawX = x + slot.x();
			int width = slot.width();
			switch (slot.kind()) {
				case 'E' -> {
					MutableComponent en = styledSegment(fit(font, original, width),
						settings.englishRgb(selected), settings.englishItalic());
					graphics.text(font, en, drawX, y, fallbackColor);
				}
				case 'U' -> {
					String shown = fit(font, usage, width);
					if (!shown.isEmpty()) {
						graphics.text(font, shown, drawX, y, usageColor);
					}
				}
				case 'Z' -> {
					if (label != null) {
						MutableComponent zh = styledSegment(fit(font, label, width),
							settings.chineseRgb(selected), settings.chineseItalic());
						graphics.text(font, zh, drawX, y, fallbackColor);
					} else if (chineseOnly) {
						MutableComponent fallback = styledSegment(fit(font, original, width),
							settings.englishRgb(selected), settings.englishItalic());
						graphics.text(font, fallback, drawX, y, fallbackColor);
					}
				}
				default -> {
				}
			}
		}
	}

	// 同开紧凑：合并为单行，默认 英文:用途:中文；中文在前时 用途:中文:英文。
	private static void drawCombinedCompact(GuiGraphicsExtractor graphics, Font font,
			CommandAnnotationSettings settings, String original, String label, String usage, int x, int y,
			int fallbackColor, boolean selected, int maxWidth) {
		boolean hasUsage = usage != null && !usage.isEmpty();
		List<Character> order = combinedCompactOrder(settings, hasUsage, label != null);
		int usageColor = selected ? 0xFFC8C8C8 : 0xFF8A8A8A;
		Segment english = new Segment(original, settings.englishRgb(selected), settings.englishItalic());
		Segment chinese = label == null ? null
			: new Segment(label, settings.chineseRgb(selected), settings.chineseItalic());
		Segment usageSegment = hasUsage ? new Segment(usage, usageColor, false) : null;
		List<Segment> segments = new ArrayList<>(order.size());
		for (char kind : order) {
			switch (kind) {
				case 'E' -> addIfPresent(segments, english);
				case 'U' -> addIfPresent(segments, usageSegment);
				case 'Z' -> addIfPresent(segments, label != null ? chinese : english);
				default -> {
				}
			}
		}
		drawSegments(graphics, font, segments, x, y, fallbackColor, maxWidth);
	}

	private static void addIfPresent(List<Segment> segments, Segment segment) {
		if (segment != null && segment.text() != null && !segment.text().isEmpty()) {
			segments.add(segment);
		}
	}

	// 单行多段样式绘制：超出可用宽度时按段截断并追加省略号。
	private static void drawSegments(GuiGraphicsExtractor graphics, Font font, List<Segment> source,
			int x, int y, int fallbackColor, int maxWidth) {
		List<Segment> segments = new ArrayList<>(source.size());
		for (Segment segment : source) {
			addIfPresent(segments, segment);
		}
		if (segments.isEmpty()) {
			return;
		}
		int colonWidth = font.width(":");
		MutableComponent full = Component.literal("");
		int totalWidth = 0;
		for (int i = 0; i < segments.size(); i++) {
			if (i > 0) {
				full.append(Component.literal(":"));
				totalWidth += colonWidth;
			}
			Segment segment = segments.get(i);
			full.append(styledSegment(segment.text(), segment.rgb(), segment.italic()));
			totalWidth += font.width(segment.text());
		}
		if (maxWidth <= 0) {
			return;
		}
		if (totalWidth <= maxWidth) {
			graphics.text(font, full, x, y, fallbackColor);
			return;
		}
		int ellipsisWidth = font.width(ELLIPSIS);
		int remaining = maxWidth - ellipsisWidth;
		if (remaining < 0) {
			return;
		}
		MutableComponent truncatedLine = Component.literal("");
		boolean truncated = false;
		for (int i = 0; i < segments.size(); i++) {
			Segment segment = segments.get(i);
			int sepWidth = i > 0 ? colonWidth : 0;
			if (sepWidth > remaining) {
				truncated = true;
				break;
			}
			String text = segment.text();
			int textWidth = font.width(text);
			if (sepWidth + textWidth <= remaining) {
				if (i > 0) {
					truncatedLine.append(Component.literal(":"));
					remaining -= sepWidth;
				}
				truncatedLine.append(styledSegment(text, segment.rgb(), segment.italic()));
				remaining -= textWidth;
				continue;
			}
			int budget = remaining - sepWidth;
			if (budget > 0) {
				String piece = font.plainSubstrByWidth(text, budget);
				if (!piece.isEmpty()) {
					if (i > 0) {
						truncatedLine.append(Component.literal(":"));
					}
					truncatedLine.append(styledSegment(piece, segment.rgb(), segment.italic()));
				} else if (i > 0 && !truncatedLine.getSiblings().isEmpty()) {
					truncatedLine.append(Component.literal(":"));
				}
			}
			truncated = true;
			break;
		}
		if (truncated) {
			truncatedLine.append(Component.literal(ELLIPSIS));
		}
		graphics.text(font, truncatedLine, x, y, fallbackColor);
	}

	private static MutableComponent styledSegment(String text, int rgb, boolean italic) {
		return Component.literal(text).withStyle(style -> style.withColor(rgb).withItalic(italic));
	}

	// 按可用像素宽度截断，超出时以省略号结尾。
	static String fit(Font font, String text, int available) {
		int max = available - 1;
		if (max <= 0) {
			return "";
		}
		if (font.width(text) <= max) {
			return text;
		}
		int ellipsisWidth = font.width(ELLIPSIS);
		if (ellipsisWidth > max) {
			return "";
		}
		int budget = max - ellipsisWidth;
		if (budget <= 0) {
			return ELLIPSIS;
		}
		return font.plainSubstrByWidth(text, budget) + ELLIPSIS;
	}
}
