package com.gtzc.tweakify.client.ui;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.EntityHighlightPresetColor;
import com.gtzc.tweakify.client.config.EntityHighlightPresetStyle;
import com.gtzc.tweakify.client.config.TweakifyModConfigOptions;
import com.gtzc.tweakify.config.HighlightPreset;
import com.gtzc.tweakify.config.HighlightPresetCodec;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 高亮预设列表编辑器：预设按列表顺序决定优先级，靠前的先匹配。
 *
 * <p>增删改与排序立即写回配置（{@link TweakifyModConfig#applyAndSave}）：写盘失败时
 * 配置层整体回滚，本界面重新从配置读取，避免界面与磁盘状态不一致。
 */
public final class HighlightPresetEditorScreen extends Screen {
	private static final int ROW_HEIGHT = 34;
	private static final int MAX_VISIBLE_ROWS = 9;
	private static final long DELETE_CONFIRM_MS = 5000L;
	private static final int ERROR_COLOR = 0xFFFF5555;
	private static final int SUCCESS_COLOR = 0xFF55FF55;
	private static final int TEXT_COLOR = 0xFFE0E0E0;
	private static final int MUTED_COLOR = 0xFFA0A0A0;
	private static final int PANEL_TOP = 48;
	private static final int PANEL_MAX_WIDTH = 620;
	private static final int EDIT_WIDTH = 56;
	private static final int ARROW_WIDTH = 18;
	private static final int DELETE_WIDTH = 20;
	private static final int ACTION_GAP = 4;
	private static final int PANEL_BACKGROUND = 0x30000000;
	private static final int PANEL_BORDER = 0x40FFFFFF;
	private static final int ROW_BACKGROUND_EVEN = 0x18FFFFFF;
	private static final int ROW_BACKGROUND_ODD = 0x0CFFFFFF;
	private static final int ROW_HOVER = 0x30FFFFFF;

	private final Screen parent;
	private final List<HighlightPreset> presets = new ArrayList<>();
	private final List<Button> rowButtons = new ArrayList<>();
	private int panelLeft;
	private int panelRight;
	private int panelBottom;
	private int scrollOffset;
	private String pendingDelete;
	private long pendingDeleteAt;
	private Component status = Component.empty();
	private int statusColor = TEXT_COLOR;

	public HighlightPresetEditorScreen(Screen parent) {
		super(Component.translatable("tweakify-mod.gui.highlight_preset.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(PANEL_MAX_WIDTH, Math.max(200, this.width - 24));
		this.panelLeft = (this.width - panelWidth) / 2;
		this.panelRight = this.panelLeft + panelWidth;
		this.panelBottom = this.height - 58;
		super.init();
		this.reloadFromConfig();
		this.addPresetButtons();
	}

	private void reloadFromConfig() {
		this.presets.clear();
		this.presets.addAll(TweakifyMod.config().getHighlightPresets());
		this.pendingDelete = null;
		this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.maxScroll()));
		this.rebuildRows();
	}

	private void addPresetButtons() {
		int center = this.width / 2;
		int buttonWidth = Math.max(60, Math.min(100, (this.width - 32) / 2));
		int groupWidth = buttonWidth * 2 + 8;
		int start = center - groupWidth / 2;
		this.addRenderableWidget(Button.builder(
				Component.translatable("tweakify-mod.gui.highlight_preset.add"), button -> this.addPreset())
			.bounds(start, this.height - 30, buttonWidth, 20).build());
		this.addRenderableWidget(Button.builder(
				Component.translatable("tweakify-mod.gui.highlight_preset.back"), button -> this.onClose())
			.bounds(start + buttonWidth + 8, this.height - 30, buttonWidth, 20).build());
	}

	private void addPreset() {
		if (this.presets.size() >= HighlightPresetCodec.MAX_PRESETS) {
			this.setStatus(Component.translatable("tweakify-mod.gui.highlight_preset.limit",
				HighlightPresetCodec.MAX_PRESETS), ERROR_COLOR);
			return;
		}
		String name = Component.translatable(
			"tweakify-mod.gui.highlight_preset.default_name", this.presets.size() + 1).getString();
		HighlightPreset preset = new HighlightPreset(name, true,
			TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT,
			TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, List.of());
		this.openEditor(-1, preset);
	}

	// index < 0 表示新增；保存时追加到列表末尾。
	private void openEditor(int index, HighlightPreset preset) {
		HighlightPresetEditScreen editor = new HighlightPresetEditScreen(this, preset, updated -> {
			if (index < 0) {
				this.presets.add(updated);
				// 新增项在列表末尾：滚到末尾让用户立刻看到它。
				this.scrollOffset = this.maxScroll();
			} else if (index < this.presets.size()) {
				this.presets.set(index, updated);
			}
			this.persist();
			this.rebuildRows();
		});
		this.minecraft.setScreenAndShow(editor);
	}

	private void rebuildRows() {
		// 删除/滚动后列表可能变短：先夹紧偏移，避免停在超出末尾的空页面。
		this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.maxScroll()));
		for (Button button : this.rowButtons) {
			this.removeWidget(button);
		}
		this.rowButtons.clear();

		int buttonsX = this.rowButtonsX();
		for (int row = 0; row < this.visibleRows() && this.scrollOffset + row < this.presets.size(); row++) {
			int index = this.scrollOffset + row;
			HighlightPreset preset = this.presets.get(index);
			int y = this.listTop() + row * ROW_HEIGHT + 7;
			int x = buttonsX;

			Button edit = Button.builder(
					Component.translatable("tweakify-mod.gui.highlight_preset.edit"),
					button -> this.openEditor(index, preset))
				.bounds(x, y, EDIT_WIDTH, 20).build();
			x += EDIT_WIDTH + ACTION_GAP;
			Button up = Button.builder(Component.literal("↑"), button -> this.move(index, -1))
				.bounds(x, y, ARROW_WIDTH, 20).build();
			up.active = index > 0;
			x += ARROW_WIDTH + ACTION_GAP;
			Button down = Button.builder(Component.literal("↓"), button -> this.move(index, 1))
				.bounds(x, y, ARROW_WIDTH, 20).build();
			down.active = index < this.presets.size() - 1;
			x += ARROW_WIDTH + ACTION_GAP;
			Button delete = Button.builder(Component.literal("×"), button -> this.requestDelete(index))
				.bounds(x, y, DELETE_WIDTH, 20).build();
			delete.setTooltip(Tooltip.create(
				Component.translatable("tweakify-mod.gui.highlight_preset.delete")));

			this.addRenderableWidget(edit);
			this.addRenderableWidget(up);
			this.addRenderableWidget(down);
			this.addRenderableWidget(delete);
			this.rowButtons.add(edit);
			this.rowButtons.add(up);
			this.rowButtons.add(down);
			this.rowButtons.add(delete);
		}
	}

	private void move(int index, int delta) {
		int target = index + delta;
		if (target < 0 || target >= this.presets.size()) {
			return;
		}
		HighlightPreset preset = this.presets.remove(index);
		this.presets.add(target, preset);
		this.pendingDelete = null;
		this.persist();
		this.rebuildRows();
	}

	private void requestDelete(int index) {
		if (index < 0 || index >= this.presets.size()) {
			return;
		}
		String key = index + ":" + this.presets.get(index).name();
		long now = System.currentTimeMillis();
		if (!key.equals(this.pendingDelete) || now - this.pendingDeleteAt > DELETE_CONFIRM_MS) {
			this.pendingDelete = key;
			this.pendingDeleteAt = now;
			this.setStatus(Component.translatable("tweakify-mod.gui.highlight_preset.delete_confirm",
				this.displayName(index)), ERROR_COLOR);
			return;
		}
		this.pendingDelete = null;
		this.presets.remove(index);
		this.persist();
		this.rebuildRows();
	}

	private void persist() {
		TweakifyModConfig config = TweakifyMod.config();
		List<String> encoded = HighlightPresetCodec.encodeAll(this.presets);
		if (encoded.equals(config.getStringList(TweakifyModConfig.HIGHLIGHT_PRESETS_FIELD))) {
			return;
		}
		TweakifyModConfig.ApplyResult result = config.applyAndSave(() -> {
			config.setStringList(TweakifyModConfig.HIGHLIGHT_PRESETS_FIELD, encoded);
			return true;
		});
		if (result == TweakifyModConfig.ApplyResult.SAVE_FAILED) {
			this.setStatus(Component.translatable("tweakify-mod.gui.highlight_preset.save_failed"), ERROR_COLOR);
			this.reloadFromConfig();
			return;
		}
		TweakifyModConfigOptions.syncFromConfig();
		this.setStatus(Component.translatable("tweakify-mod.gui.highlight_preset.saved"), SUCCESS_COLOR);
	}

	private String displayName(int index) {
		HighlightPreset preset = this.presets.get(index);
		return preset.name().isBlank()
			? Component.translatable("tweakify-mod.gui.highlight_preset.default_name", index + 1).getString()
			: preset.name();
	}

	private String summary(HighlightPreset preset) {
		String enabled = Component.translatable(preset.enabled()
			? "tweakify-mod.gui.highlight_preset.enabled"
			: "tweakify-mod.gui.highlight_preset.disabled").getString();
		String style = EntityHighlightPresetStyle.fromCode(preset.style()).getDisplayName();
		String color = EntityHighlightPresetColor.fromCode(preset.color()).getDisplayName();
		String entities = Component.translatable(
			"tweakify-mod.gui.highlight_preset.entity_count", preset.entities().size()).getString();
		return enabled + " · " + style + " · " + color + " · " + entities;
	}

	private int visibleRows() {
		int available = this.panelBottom - this.listTop() - 8;
		return Math.max(1, Math.min(MAX_VISIBLE_ROWS, available / ROW_HEIGHT));
	}

	private int listTop() {
		return PANEL_TOP + 12;
	}

	// 行按钮的起始 X：右侧固定 12 像素留白，删除用紧凑的 × 按钮节省文字宽度。
	private int rowButtonsX() {
		int totalWidth = EDIT_WIDTH + ARROW_WIDTH * 2 + DELETE_WIDTH + ACTION_GAP * 3;
		return Math.max(this.panelLeft + 8, this.panelRight - 12 - totalWidth);
	}

	private int rowTextLeft() {
		return this.panelLeft + 18;
	}

	// 行文字可用宽度：与按钮列保留 8 像素间隔，避免文字/点击区域重叠。
	private int rowTextWidth() {
		return Math.max(0, this.rowButtonsX() - this.rowTextLeft() - 8);
	}

	private int maxScroll() {
		return Math.max(0, this.presets.size() - this.visibleRows());
	}

	private void setStatus(Component status, int color) {
		this.status = status;
		this.statusColor = color;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (this.presets.size() > this.visibleRows()) {
			int next = Math.max(0, Math.min(this.maxScroll(),
				this.scrollOffset - (int) Math.signum(scrollY)));
			if (next != this.scrollOffset) {
				this.scrollOffset = next;
				this.rebuildRows();
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(gui, mouseX, mouseY, partialTick);
		this.drawPanel(gui, this.panelLeft, PANEL_TOP, this.panelRight, this.panelBottom);
		for (int row = 0; row < this.visibleRows() && this.scrollOffset + row < this.presets.size(); row++) {
			int index = this.scrollOffset + row;
			int rowY = this.listTop() + row * ROW_HEIGHT;
			boolean hover = mouseX >= this.panelLeft + 8 && mouseX < this.panelRight - 8
				&& mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
			int background = hover ? ROW_HOVER
				: (index % 2 == 0 ? ROW_BACKGROUND_EVEN : ROW_BACKGROUND_ODD);
			gui.fill(this.panelLeft + 8, rowY, this.panelRight - 8, rowY + ROW_HEIGHT - 2, background);
			HighlightPreset preset = this.presets.get(index);
			int accent = this.isPendingDelete(index) ? ERROR_COLOR
				: preset.enabled() ? SUCCESS_COLOR : 0xFF777777;
			gui.fill(this.panelLeft + 10, rowY + 7, this.panelLeft + 12, rowY + ROW_HEIGHT - 9, accent);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(gui, mouseX, mouseY, partialTick);

		String title = this.title.getString();
		String titleText = this.font.plainSubstrByWidth(title, this.width - 40);
		gui.text(this.font, titleText, (this.width - this.font.width(titleText)) / 2,
			14, 0xFFFFFFFF, true);

		int panelWidth = this.panelRight - this.panelLeft;
		String listHint = Component.translatable("tweakify-mod.gui.highlight_preset.list").getString();
		String scrollHint = this.presets.size() > this.visibleRows() && this.scrollOffset < this.maxScroll()
			? Component.translatable("tweakify-mod.gui.highlight_preset.scroll_hint").getString() : "";
		int scrollWidth = scrollHint.isEmpty() ? 0 : this.font.width(scrollHint) + 16;
		int hintWidth = Math.max(0, panelWidth - 24 - scrollWidth);
		if (hintWidth > 20) {
			gui.text(this.font, this.font.plainSubstrByWidth(listHint, hintWidth),
				this.panelLeft + 12, 34, MUTED_COLOR, false);
		}
		if (!scrollHint.isEmpty()) {
			gui.text(this.font, scrollHint, this.panelRight - 12 - this.font.width(scrollHint),
				34, MUTED_COLOR, false);
		}

		if (this.presets.isEmpty()) {
			String empty = this.font.plainSubstrByWidth(
				Component.translatable("tweakify-mod.gui.highlight_preset.empty").getString(), panelWidth - 24);
			int emptyY = this.listTop() + (this.panelBottom - this.listTop()) / 2 - 4;
			gui.text(this.font, empty, this.panelLeft + (panelWidth - this.font.width(empty)) / 2,
				emptyY, MUTED_COLOR, false);
		} else {
			int textWidth = this.rowTextWidth();
			int textLeft = this.rowTextLeft();
			for (int row = 0; row < this.visibleRows() && this.scrollOffset + row < this.presets.size(); row++) {
				int index = this.scrollOffset + row;
				HighlightPreset preset = this.presets.get(index);
				int rowY = this.listTop() + row * ROW_HEIGHT;
				boolean pending = this.isPendingDelete(index);
				int nameColor = pending ? ERROR_COLOR : preset.enabled() ? TEXT_COLOR : MUTED_COLOR;
				if (textWidth > 0) {
					String name = this.font.plainSubstrByWidth(
						"#" + (index + 1) + "  " + this.displayName(index), textWidth);
					gui.text(this.font, name, textLeft, rowY + 4, nameColor, false);
					gui.text(this.font, this.font.plainSubstrByWidth(this.summary(preset), textWidth),
						textLeft, rowY + 17, MUTED_COLOR, false);
				}
			}
		}

		if (!this.status.getString().isEmpty()) {
			gui.text(this.font, this.font.plainSubstrByWidth(this.status.getString(), panelWidth - 24),
				this.panelLeft + 12, this.height - 46, this.statusColor, false);
		}
	}

	private void drawPanel(GuiGraphicsExtractor gui, int left, int top, int right, int bottom) {
		gui.fill(left, top, right, bottom, PANEL_BACKGROUND);
		gui.fill(left, top, right, top + 1, PANEL_BORDER);
		gui.fill(left, bottom - 1, right, bottom, PANEL_BORDER);
		gui.fill(left, top, left + 1, bottom, PANEL_BORDER);
		gui.fill(right - 1, top, right, bottom, PANEL_BORDER);
	}

	private boolean isPendingDelete(int index) {
		if (this.pendingDelete == null
			|| System.currentTimeMillis() - this.pendingDeleteAt > DELETE_CONFIRM_MS) {
			return false;
		}
		return this.pendingDelete.equals(index + ":" + this.presets.get(index).name());
	}

	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(this.parent);
	}
}
