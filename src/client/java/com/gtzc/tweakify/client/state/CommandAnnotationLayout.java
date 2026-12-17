package com.gtzc.tweakify.client.state;

/**
 * 指令注释候选列表的列宽快照（由 CommandSuggestions.showSuggestions 计算并缓存）。
 *
 * <p>Columns 模式（仅注释）使用 englishWidth/chineseWidth 双列对齐；
 * Combined 模式（指令用途与指令注释同开）使用英文/用途/注释三列，
 * 指令用途固定在注释左侧；compact 表示紧凑单行布局（冒号分隔、按总宽度截断）；
 * 只有用途时只使用 usageWidth 作为右侧留白预算。
 */
public record CommandAnnotationLayout(int englishWidth, int chineseWidth, int usageWidth,
		boolean twoColumns, boolean combined, boolean compact, int totalWidth) {
	public static final int GAP = 8;

	public interface Owner {
		CommandAnnotationLayout tweakify$getCommandAnnotationLayout();
	}
}
