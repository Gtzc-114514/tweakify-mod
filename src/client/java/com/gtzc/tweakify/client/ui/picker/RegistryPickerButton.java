package com.gtzc.tweakify.client.ui.picker;

import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

/**
 * 字符串列表行右侧的格子按钮：点击打开图形选择器。
 *
 * <p>按钮本身不显示文字，绘制 2x2 的小方格作为“选择器”图标；
 * 悬停提示走语言文件，说明按钮用途。
 */
public final class RegistryPickerButton extends ButtonGeneric {
	public RegistryPickerButton(int x, int y, int width, int height) {
		super(x, y, width, height, "", StringUtils.translate("tweakify-mod.gui.picker.open"));
	}

	@Override
	public void render(GuiContext graphics, int mouseX, int mouseY, boolean selected) {
		super.render(graphics, mouseX, mouseY, selected);
		int left = this.getX() + (this.getWidth() - 9) / 2;
		int top = this.getY() + (this.getHeight() - 9) / 2;
		for (int row = 0; row < 2; row++) {
			for (int column = 0; column < 2; column++) {
				int tileX = left + column * 5;
				int tileY = top + row * 5;
				RenderUtils.drawRect(graphics, tileX + 1, tileY + 1, 4, 4, 0xFF373737);
				RenderUtils.drawRect(graphics, tileX, tileY, 4, 4, 0xFFF0F0F0);
			}
		}
	}
}
