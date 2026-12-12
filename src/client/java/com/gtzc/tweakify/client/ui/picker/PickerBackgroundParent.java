package com.gtzc.tweakify.client.ui.picker;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 选择器的父界面：选择器打开时只渲染该界面的背景内容，
 * 用于隐藏父界面的底部操作按钮（保存 / 取消），避免它们出现在选择器面板下方。
 */
public interface PickerBackgroundParent {
	void extractPickerBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float ticks);
}
