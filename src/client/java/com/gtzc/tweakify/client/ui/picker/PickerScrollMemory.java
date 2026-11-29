package com.gtzc.tweakify.client.ui.picker;

import fi.dy.masa.malilib.gui.GuiStringListEdit;
import fi.dy.masa.malilib.gui.widgets.WidgetListBase;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 选择器的滚动位置记忆：打开选择器会替换编辑界面，返回重建后恢复到原来的滚动位置，
 * 避免长列表每次从顶部重新翻找。
 */
public final class PickerScrollMemory {
	private static final Map<GuiStringListEdit, Integer> SCROLL_POSITIONS = new WeakHashMap<>();

	private PickerScrollMemory() {
	}

	public static void rememberScroll(GuiStringListEdit editor, WidgetListBase<?, ?> list) {
		if (list != null) {
			SCROLL_POSITIONS.put(editor, list.getScrollbar().getValue());
		}
	}

	// 编辑界面重建后恢复一次；没有记忆时保持默认位置。
	public static void restore(GuiStringListEdit editor, WidgetListBase<?, ?> list) {
		Integer scroll = SCROLL_POSITIONS.remove(editor);
		if (scroll != null && list != null) {
			list.getScrollbar().setValue(scroll);
		}
	}
}
