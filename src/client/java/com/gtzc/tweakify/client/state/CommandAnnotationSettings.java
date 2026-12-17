package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.client.config.CommandAnnotationColor;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;

/**
 * 指令注释的显示样式快照：排列顺序、候选布局、行数档位与英文/中文普通/选中颜色和斜体。
 * 默认值与参考模组「指令汉语对照」一致。
 */
public record CommandAnnotationSettings(String order, String layout, String rows,
		int englishNormalRgb, int englishSelectedRgb, boolean englishItalic,
		int chineseNormalRgb, int chineseSelectedRgb, boolean chineseItalic) {

	public static CommandAnnotationSettings from(FunctionConfig functions) {
		return new CommandAnnotationSettings(
			functions.commandAnnotationOrder,
			functions.commandAnnotationLayout,
			functions.commandAnnotationRows,
			rgb(functions.commandAnnotationEnglishNormalColor),
			rgb(functions.commandAnnotationEnglishSelectedColor),
			functions.commandAnnotationEnglishItalic,
			rgb(functions.commandAnnotationChineseNormalColor),
			rgb(functions.commandAnnotationChineseSelectedColor),
			functions.commandAnnotationChineseItalic);
	}

	private static int rgb(String colorCode) {
		return CommandAnnotationColor.fromCode(colorCode).argb() & 0xFFFFFF;
	}

	public boolean chineseFirst() {
		return TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST.equals(this.order);
	}

	public boolean showEnglish() {
		return !TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY.equals(this.order);
	}

	public boolean showChinese() {
		return !TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY.equals(this.order);
	}

	// 是否选择了双列布局（与排列顺序无关；双开时也按它区分 columns/compact）。
	public boolean columnsLayout() {
		return TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS.equals(this.layout);
	}

	// 双列只在「双列 + 中英并排」时启用；单语显示保持单列。
	public boolean twoColumns() {
		return columnsLayout()
			&& (TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST.equals(this.order)
				|| TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST.equals(this.order));
	}

	// 与参考实现相同的行数公式：最多 rows 档位上限，并按屏幕高度截断。
	public int suggestionRows(int screenHeight) {
		int limit = TweakifyModConfig.commandAnnotationRowsLimit(this.rows);
		return Math.max(1, Math.min(limit, (screenHeight - 17) / 12));
	}

	public int englishRgb(boolean selected) {
		return selected ? this.englishSelectedRgb : this.englishNormalRgb;
	}

	public int chineseRgb(boolean selected) {
		return selected ? this.chineseSelectedRgb : this.chineseNormalRgb;
	}
}
