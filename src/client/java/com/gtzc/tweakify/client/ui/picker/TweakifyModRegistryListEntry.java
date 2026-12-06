package com.gtzc.tweakify.client.ui.picker;

import com.mojang.blaze3d.platform.InputConstants;
import fi.dy.masa.malilib.config.IConfigStringList;
import fi.dy.masa.malilib.gui.GuiStringListEdit;
import fi.dy.masa.malilib.gui.GuiTextFieldGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetListStringListEdit;
import fi.dy.masa.malilib.gui.widgets.WidgetStringListEditEntry;
import fi.dy.masa.malilib.gui.wrappers.TextFieldWrapper;
import fi.dy.masa.malilib.render.GuiContext;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Set;

/**
 * 带图标与选择器按钮的字符串列表行：左侧显示当前 ID 对应的物品/实体图标，
 * 右侧的格子按钮打开图形选择器。
 *
 * <p>选择结果只写回当前行（空列表的占位行则直接插入第一项），
 * 仍由原编辑界面负责保存；布局复用 MaLiLib 的行号、文本框与动作按钮位置。
 */
public final class TweakifyModRegistryListEntry extends WidgetStringListEditEntry {
	private final Set<RegistryIndex.Kind> kinds;
	private final GuiStringListEdit screen;
	private String lastValue;
	private RegistryIndex.Entry lastIcon;

	public TweakifyModRegistryListEntry(int x, int y, int width, int height, int index, boolean odd,
			String initial, String def, WidgetListStringListEdit parent, GuiStringListEdit screen,
			Set<RegistryIndex.Kind> kinds) {
		super(x, y, width, height, index, odd, initial, def, parent);
		this.screen = screen;
		this.kinds = kinds;
		this.addButton(new RegistryPickerButton(x + width - 18, y + 1, 16, 20),
			(button, mouse) -> this.open());
	}

	// 文本框右移 20px 给图标让位、缩短 38px 给右侧按钮让位；重置按钮同步左移。
	@Override
	protected int addTextField(int x, int y, int resetX, int width, int height, String value) {
		return super.addTextField(x + 20, y, resetX - 18, width - 38, height, value);
	}

	@Override
	public void render(GuiContext ctx, int mouseX, int mouseY, boolean selected) {
		super.render(ctx, mouseX, mouseY, selected);
		if (this.isDummy() || this.textField == null) {
			return;
		}
		String value = this.textField.textField().getValue();
		if (!value.equals(this.lastValue)) {
			this.lastValue = value;
			this.lastIcon = RegistryIndex.first(value, this.kinds);
		}
		if (this.lastIcon != null) {
			ctx.renderItem(this.lastIcon.icon(), this.x + 22, this.y + 3);
		}
	}

	@Override
	protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick) {
		return this.clickIcon(click.x(), click.y(), click.button())
			|| super.onMouseClickedImpl(click, doubleClick);
	}

	private boolean clickIcon(double mouseX, double mouseY, int button) {
		if (button == InputConstants.MOUSE_BUTTON_LEFT && this.lastIcon != null
			&& mouseX >= this.x + 22 && mouseX < this.x + 38
			&& mouseY >= this.y + 3 && mouseY < this.y + 19) {
			this.open();
			return true;
		}
		return false;
	}

	private void open() {
		PickerScrollMemory.rememberScroll(this.screen, this.parent);
		RegistryPickerScreen.openSingle(this.screen, this.kinds, entry -> this.applyValue(entry.id()));
	}

	// 真实行改写文本框并立即写回配置；选择器返回会重建对话框，只改文本框会丢失选择。
	// 空列表占位行直接插入第一项。
	private void applyValue(String id) {
		if (this.isDummy()) {
			IConfigStringList config = this.parent.getConfig();
			if (config.getStrings().isEmpty()) {
				config.getStrings().add(id);
				config.markDirty();
				config.setModified();
			}
			this.parent.markConfigsModified();
			return;
		}
		this.textField.textField().setValue(id);
		this.textField.textField().moveCursorToEnd(false);
		notifyTextChanged(this.textField);
		this.applyNewValueToConfig();
		this.parent.markConfigsModified();
	}

	// 触发文本框监听器：TextFieldWrapper 的通配符捕获需要经由泛型方法传递。
	private static <T extends GuiTextFieldGeneric> void notifyTextChanged(TextFieldWrapper<T> wrapper) {
		T field = wrapper.textField();
		wrapper.listener().onTextChange(field);
	}
}
