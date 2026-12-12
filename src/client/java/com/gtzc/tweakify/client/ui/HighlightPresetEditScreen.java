package com.gtzc.tweakify.client.ui;

import com.gtzc.tweakify.client.config.EntityHighlightPresetColor;
import com.gtzc.tweakify.client.config.EntityHighlightPresetStyle;
import com.gtzc.tweakify.client.ui.picker.PickerBackgroundParent;
import com.gtzc.tweakify.client.ui.picker.RegistryIndex;
import com.gtzc.tweakify.client.ui.picker.RegistryPickerPolicy;
import com.gtzc.tweakify.client.ui.picker.RegistryPickerScreen;
import com.gtzc.tweakify.config.EntityHighlightMatcher;
import com.gtzc.tweakify.config.HighlightPreset;
import com.gtzc.tweakify.config.HighlightPresetCodec;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 单个高亮预设的编辑界面：名称、启用状态、样式、颜色与内嵌实体选择器列表。
 *
 * <p>实体选择器不再通过独立对话框编辑，而是直接在本界面增删；每行支持精确 ID、
 * 命名空间通配（modid:*）与实体标签（#minecraft:skeletons），并可通过行内按钮
 * 打开图形选择器，或在输入框中按 Tab 补全/循环候选。
 */
public final class HighlightPresetEditScreen extends Screen implements PickerBackgroundParent {
	private static final int ERROR_COLOR = 0xFFFF5555;
	private static final int MUTED_COLOR = 0xFFA0A0A0;
	private static final int PANEL_TOP = 36;
	private static final int PANEL_BOTTOM_MARGIN = 56;
	private static final int NAME_LABEL_Y = 44;
	private static final int NAME_FIELD_Y = 56;
	private static final int STYLE_LABEL_Y = 86;
	private static final int STYLE_BUTTON_Y = 96;
	private static final int ENTITY_LABEL_Y = 124;
	private static final int ENTITY_HEADER_BUTTON_Y = 122;
	private static final int ENTITY_LIST_TOP = 148;
	private static final int ENTITY_ROW_HEIGHT = 26;
	private static final int ENTITY_FIELD_HEIGHT = 20;
	private static final int ENTITY_ACTION_SIZE = 20;
	private static final int ENTITY_ICON_SIZE = 16;
	private static final int ENTITY_ICON_GAP = 4;
	private static final int ENTITY_ADD_WIDTH = 90;
	private static final int ACTION_GAP = 4;
	private static final int SEPARATOR_1_Y = 82;
	private static final int SEPARATOR_2_Y = 118;
	private static final int PANEL_BACKGROUND = 0x30000000;
	private static final int PANEL_BORDER = 0x40FFFFFF;
	private static final int SEPARATOR_COLOR = 0x20FFFFFF;
	private static final int COMPLETION_MAX_ROWS = 8;
	private static final int COMPLETION_ROW_HEIGHT = 10;
	private static final int COMPLETION_PADDING = 2;
	private static final int COMPLETION_BACKGROUND = 0xF0100010;
	private static final int COMPLETION_HIGHLIGHT = 0xFF3377CC;
	private static final int COMPLETION_TEXT = 0xFFE0E0E0;
	private static final int COMPLETION_TEXT_HIGHLIGHT = 0xFFFFFFFF;

	// SDL scancode：Enter / Escape / Tab / Down / Up。
	private static final int KEY_ENTER = 40;
	private static final int KEY_ESCAPE = 41;
	private static final int KEY_TAB = 43;
	private static final int KEY_DOWN = 81;
	private static final int KEY_UP = 82;

	private final Screen parent;
	private final Consumer<HighlightPreset> onSave;
	private final String initialName;
	private final List<String> entityDraft = new ArrayList<>();
	private final List<EntityRow> entityRows = new ArrayList<>();
	private EditBox nameField;
	private Button enabledButton;
	private Button styleButton;
	private Button colorButton;
	private Button saveButton;
	private Button cancelButton;
	private boolean pickerBackground;
	private boolean enabled;
	private EntityHighlightPresetStyle style;
	private EntityHighlightPresetColor color;
	private Component status = Component.empty();
	private int styleButtonX;
	private int colorButtonX;
	private int contentLeft;
	private int contentRight;
	private int contentWidth;
	private int panelLeft;
	private int panelRight;
	private int panelBottom;
	private int entityAddButtonX;
	private int entityScroll;
	private int focusEntityIndex = -1;
	private int pendingPickRow = -1;
	private String pendingPickValue;

	private EntityRow completionRow;
	private List<String> completionCandidates = List.of();
	private int completionIndex;
	private int completionScroll;
	private int completionMenuX;
	private int completionMenuY;
	private int completionMenuWidth;
	private int completionMenuRows;

	private static final class EntityRow {
		private final int index;
		private final EditBox field;
		private final Button picker;
		private final Button remove;
		// 行内图标缓存：文本不变时不重复查注册表。
		private String lastIconValue;
		private RegistryIndex.Entry lastIcon;

		private EntityRow(int index, EditBox field, Button picker, Button remove) {
			this.index = index;
			this.field = field;
			this.picker = picker;
			this.remove = remove;
		}
	}

	public HighlightPresetEditScreen(Screen parent, HighlightPreset preset,
									 Consumer<HighlightPreset> onSave) {
		super(Component.translatable("tweakify-mod.gui.highlight_preset.edit_title"));
		this.parent = parent;
		this.onSave = onSave;
		this.initialName = preset.name();
		this.entityDraft.addAll(preset.entities());
		this.enabled = preset.enabled();
		this.style = EntityHighlightPresetStyle.fromCode(preset.style());
		this.color = EntityHighlightPresetColor.fromCode(preset.color());
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(560, Math.max(160, this.width - 24));
		this.panelLeft = (this.width - panelWidth) / 2;
		this.panelRight = this.panelLeft + panelWidth;
		this.panelBottom = this.height - PANEL_BOTTOM_MARGIN;
		this.contentLeft = this.panelLeft + 16;
		this.contentRight = this.panelRight - 16;
		this.contentWidth = this.contentRight - this.contentLeft;

		int previousFocus = this.focusedEntityIndex();
		this.commitEntityFields();
		this.applyPendingPick();
		this.closeCompletion();
		this.removeEntityRowWidgets();
		this.entityRows.clear();
		if (this.focusEntityIndex < 0) {
			this.focusEntityIndex = previousFocus;
		}

		String currentName = this.nameField == null ? this.initialName : this.nameField.getValue();
		super.init();

		int enabledWidth = Math.min(110, Math.max(56, this.contentWidth / 3));
		int nameWidth = Math.max(40, this.contentWidth - enabledWidth - 8);
		this.nameField = new EditBox(this.font, this.contentLeft, NAME_FIELD_Y, nameWidth, 20,
			Component.translatable("tweakify-mod.gui.highlight_preset.name"));
		this.nameField.setMaxLength(HighlightPresetCodec.MAX_NAME_LENGTH);
		this.nameField.setValue(currentName);
		this.addRenderableWidget(this.nameField);
		this.setInitialFocus(this.nameField);

		this.enabledButton = Button.builder(Component.empty(), button -> {
				this.enabled = !this.enabled;
				this.updateButtonLabels();
			})
			.bounds(this.contentRight - enabledWidth, NAME_FIELD_Y, enabledWidth, 20).build();
		this.addRenderableWidget(this.enabledButton);

		int columnGap = 10;
		int columnWidth = Math.max(40, (this.contentWidth - columnGap) / 2);
		this.styleButtonX = this.contentLeft;
		this.colorButtonX = this.contentLeft + columnWidth + columnGap;
		this.styleButton = Button.builder(Component.empty(), button -> {
				this.style = this.nextStyle();
				this.updateButtonLabels();
			})
			.bounds(this.styleButtonX, STYLE_BUTTON_Y, columnWidth, 20).build();
		this.addRenderableWidget(this.styleButton);

		this.colorButton = Button.builder(Component.empty(), button -> {
				this.color = this.nextColor();
				this.updateButtonLabels();
			})
			.bounds(this.colorButtonX, STYLE_BUTTON_Y, columnWidth, 20).build();
		this.addRenderableWidget(this.colorButton);

		String entitiesLabel = Component.translatable("tweakify-mod.gui.highlight_preset.entities").getString();
		int addWidth = Math.min(ENTITY_ADD_WIDTH,
			Math.max(60, this.contentWidth - this.font.width(entitiesLabel) - 12));
		this.entityAddButtonX = this.contentRight - addWidth;
		this.addRenderableWidget(Button.builder(
				Component.translatable("tweakify-mod.gui.highlight_preset.entity_add"),
				button -> this.addEntity())
			.bounds(this.entityAddButtonX, ENTITY_HEADER_BUTTON_Y, addWidth, 20).build());

		this.updateButtonLabels();
		this.rebuildEntityRows();

		int buttonWidth = Math.max(60, Math.min(100, (this.width - 32) / 2));
		int center = this.width / 2;
		int groupWidth = buttonWidth * 2 + 8;
		int start = center - groupWidth / 2;
		this.saveButton = Button.builder(
				Component.translatable("tweakify-mod.gui.highlight_preset.save"), button -> this.save())
			.bounds(start, this.height - 30, buttonWidth, 20).build();
		this.addRenderableWidget(this.saveButton);
		this.cancelButton = Button.builder(
				Component.translatable("tweakify-mod.gui.highlight_preset.cancel"), button -> this.onClose())
			.bounds(start + buttonWidth + 8, this.height - 30, buttonWidth, 20).build();
		this.addRenderableWidget(this.cancelButton);
	}

	private void updateButtonLabels() {
		this.enabledButton.setMessage(Component.translatable(this.enabled
			? "tweakify-mod.gui.highlight_preset.enabled"
			: "tweakify-mod.gui.highlight_preset.disabled"));
		this.styleButton.setMessage(Component.literal(this.style.getDisplayName()));
		this.colorButton.setMessage(Component.literal(this.color.getDisplayName()));
	}

	private EntityHighlightPresetStyle nextStyle() {
		EntityHighlightPresetStyle[] values = EntityHighlightPresetStyle.values();
		return values[(this.style.ordinal() + 1) % values.length];
	}

	private EntityHighlightPresetColor nextColor() {
		EntityHighlightPresetColor[] values = EntityHighlightPresetColor.values();
		return values[(this.color.ordinal() + 1) % values.length];
	}

	private void removeEntityRowWidgets() {
		for (EntityRow row : this.entityRows) {
			this.removeWidget(row.field);
			if (row.picker != null) {
				this.removeWidget(row.picker);
			}
			this.removeWidget(row.remove);
		}
	}

	private void commitEntityFields() {
		for (EntityRow row : this.entityRows) {
			if (row.index < this.entityDraft.size()) {
				this.entityDraft.set(row.index, row.field.getValue());
			}
		}
	}

	private void applyPendingPick() {
		if (this.pendingPickRow >= 0 && this.pendingPickRow < this.entityDraft.size()
			&& this.pendingPickValue != null) {
			this.entityDraft.set(this.pendingPickRow, this.pendingPickValue);
		}
		this.pendingPickRow = -1;
		this.pendingPickValue = null;
	}

	private int focusedEntityIndex() {
		for (EntityRow row : this.entityRows) {
			if (row.field.isFocused()
				|| row.remove.isFocused()
				|| (row.picker != null && row.picker.isFocused())) {
				return row.index;
			}
		}
		return -1;
	}

	// 调用方必须先 commitEntityFields（尤其是删除后索引会变化）；本方法只重建可见行。
	private void rebuildEntityRows() {
		this.closeCompletion();
		this.removeEntityRowWidgets();
		this.entityRows.clear();

		int total = this.entityDraft.size();
		int visible = this.visibleEntityRows();
		int maxScroll = Math.max(0, total - visible);
		this.entityScroll = Math.max(0, Math.min(this.entityScroll, maxScroll));
		int focus = this.focusEntityIndex;
		this.focusEntityIndex = -1;
		boolean withPicker = RegistryPickerPolicy.enabled();
		List<Button> actionButtons = new ArrayList<>();

		for (int slot = 0; slot < visible && this.entityScroll + slot < total; slot++) {
			int index = this.entityScroll + slot;
			int rowY = ENTITY_LIST_TOP + slot * ENTITY_ROW_HEIGHT;
			int removeX = this.contentRight - ENTITY_ACTION_SIZE;
			int pickerX = removeX - ACTION_GAP - ENTITY_ACTION_SIZE;
			int fieldRight = withPicker ? pickerX - ACTION_GAP : removeX - ACTION_GAP;
			int fieldX = this.contentLeft + ENTITY_ICON_SIZE + ENTITY_ICON_GAP;
			int fieldWidth = Math.max(20, fieldRight - fieldX);

			EditBox field = new EditBox(this.font, fieldX, rowY, fieldWidth,
				ENTITY_FIELD_HEIGHT, Component.empty());
			field.setMaxLength(256);
			field.setValue(this.entityDraft.get(index));
			field.setTooltip(this.entityTooltip(field.getValue()));
			field.setResponder(value -> {
				if (index < this.entityDraft.size()) {
					this.entityDraft.set(index, value);
				}
				field.setTooltip(this.entityTooltip(value));
			});
			this.addRenderableWidget(field);

			Button remove = Button.builder(Component.literal("×"), button -> this.removeEntity(index))
				.bounds(removeX, rowY, ENTITY_ACTION_SIZE, ENTITY_FIELD_HEIGHT).build();
			remove.setTooltip(Tooltip.create(
				Component.translatable("tweakify-mod.gui.highlight_preset.delete")));

			Button picker = null;
			if (withPicker) {
				picker = Button.builder(Component.literal("…"), button -> this.openEntityPicker(index))
					.bounds(pickerX, rowY, ENTITY_ACTION_SIZE, ENTITY_FIELD_HEIGHT).build();
				picker.setTooltip(Tooltip.create(
					Component.translatable("tweakify-mod.gui.highlight_preset.entity_pick")));
			}
			this.entityRows.add(new EntityRow(index, field, picker, remove));
			actionButtons.add(remove);
			if (picker != null) {
				actionButtons.add(picker);
			}
		}
		// 先加入所有文本框再加入操作按钮，让 Tab 在实体行之间优先移动。
		for (Button button : actionButtons) {
			this.addRenderableWidget(button);
		}

		if (focus >= 0) {
			boolean focusApplied = false;
			for (EntityRow row : this.entityRows) {
				if (row.index == focus) {
					row.field.setFocused(true);
					this.setFocused(row.field);
					focusApplied = true;
					break;
				}
			}
			if (!focusApplied) {
				// 原焦点行被滚动出可见区时回到名称框，避免焦点停在已移除控件上。
				this.setFocused(this.nameField);
			}
		}
	}

	private int entityListBottom() {
		return this.panelBottom - 12;
	}

	private int visibleEntityRows() {
		int available = this.entityListBottom() - ENTITY_LIST_TOP;
		return Math.max(1, available / ENTITY_ROW_HEIGHT);
	}

	private void addEntity() {
		this.commitEntityFields();
		this.closeCompletion();
		this.entityDraft.add("");
		this.entityScroll = Math.max(0, this.entityDraft.size() - this.visibleEntityRows());
		this.focusEntityIndex = this.entityDraft.size() - 1;
		this.rebuildEntityRows();
	}

	private void removeEntity(int index) {
		int previousFocus = this.focusedEntityIndex();
		this.commitEntityFields();
		this.closeCompletion();
		if (index < 0 || index >= this.entityDraft.size()) {
			return;
		}
		this.entityDraft.remove(index);
		if (this.entityDraft.isEmpty()) {
			this.focusEntityIndex = -1;
			this.rebuildEntityRows();
			if (previousFocus >= 0) {
				this.setFocused(this.nameField);
			}
			return;
		}
		if (previousFocus == index) {
			this.focusEntityIndex = Math.min(index, this.entityDraft.size() - 1);
		} else if (previousFocus > index) {
			this.focusEntityIndex = previousFocus - 1;
		} else {
			this.focusEntityIndex = previousFocus;
		}
		this.rebuildEntityRows();
	}

	private void scrollEntities(int delta) {
		int visible = this.visibleEntityRows();
		int total = this.entityDraft.size();
		if (total <= visible) {
			return;
		}
		this.commitEntityFields();
		this.focusEntityIndex = this.focusedEntityIndex();
		int maxScroll = Math.max(0, total - visible);
		int next = Math.max(0, Math.min(maxScroll, this.entityScroll + delta));
		if (next != this.entityScroll) {
			this.entityScroll = next;
			this.rebuildEntityRows();
		}
	}

	private void openEntityPicker(int index) {
		this.commitEntityFields();
		this.closeCompletion();
		this.pendingPickRow = index;
		this.pendingPickValue = null;
		this.focusEntityIndex = index;
		RegistryPickerScreen.openSingle(this, Set.of(RegistryIndex.Kind.ENTITY), entry -> {
			this.pendingPickRow = index;
			this.pendingPickValue = entry.id();
		});
	}

	private EntityRow focusedEntityRow() {
		for (EntityRow row : this.entityRows) {
			if (row.field.isFocused()) {
				return row;
			}
		}
		return null;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (this.completionRow != null) {
			if (key == KEY_TAB || key == KEY_DOWN) {
				this.cycleCompletion(event.hasShiftDown() ? -1 : 1);
				return true;
			}
			if (key == KEY_UP) {
				this.cycleCompletion(-1);
				return true;
			}
			if (key == KEY_ENTER || key == KEY_ESCAPE) {
				this.closeCompletion();
				return true;
			}
			this.closeCompletion();
			return super.keyPressed(event);
		}
		if (key == KEY_TAB && !event.hasShiftDown()) {
			EntityRow row = this.focusedEntityRow();
			if (row != null && this.openCompletion(row)) {
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (this.completionRow != null) {
			this.closeCompletion();
		}
		return super.charTyped(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (this.completionRow != null) {
			int mouseX = (int) event.x();
			int mouseY = (int) event.y();
			boolean inside = this.completionMenuRows > 0
				&& mouseX >= this.completionMenuX - COMPLETION_PADDING
				&& mouseX <= this.completionMenuX + this.completionMenuWidth + COMPLETION_PADDING
				&& mouseY >= this.completionMenuY - COMPLETION_PADDING
				&& mouseY <= this.completionMenuY + this.completionMenuRows * COMPLETION_ROW_HEIGHT
					+ COMPLETION_PADDING;
			if (inside) {
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
					int row = Math.max(0, Math.min(
						(mouseY - this.completionMenuY) / COMPLETION_ROW_HEIGHT,
						this.completionMenuRows - 1));
					int index = Math.min(this.completionScroll + row,
						this.completionCandidates.size() - 1);
					this.completionIndex = index;
					this.applyCompletion(this.completionRow, this.completionCandidates.get(index));
				}
				this.closeCompletion();
				return true;
			}
			this.closeCompletion();
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (this.completionRow != null) {
			this.closeCompletion();
		}
		if (mouseX >= this.contentLeft && mouseX <= this.contentRight
			&& mouseY >= ENTITY_LIST_TOP && mouseY <= this.entityListBottom()) {
			int before = this.entityScroll;
			this.scrollEntities(-(int) Math.signum(scrollY));
			if (this.entityScroll != before) {
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private boolean openCompletion(EntityRow row) {
		String input = row.field.getValue().trim();
		if (input.isEmpty()) {
			return false;
		}
		List<String> candidates = this.entityCompletions(input);
		if (candidates.contains(input)) {
			// 输入已是完整候选：交回默认的 Tab 焦点切换。
			return false;
		}
		if (candidates.isEmpty()) {
			return false;
		}
		if (candidates.size() == 1) {
			this.applyCompletion(row, candidates.get(0));
			return true;
		}
		this.completionRow = row;
		this.completionCandidates = candidates;
		this.completionIndex = 0;
		this.completionScroll = 0;
		this.applyCompletion(row, candidates.get(0));
		return true;
	}

	private List<String> entityCompletions(String input) {
		String prefix = input.toLowerCase(Locale.ROOT);
		boolean hasNamespace = prefix.indexOf(':') != -1;
		List<String> candidates = new ArrayList<>();
		List<Identifier> ids = new ArrayList<>(BuiltInRegistries.ENTITY_TYPE.keySet());
		ids.sort(Comparator.comparing(Identifier::toString));
		for (Identifier id : ids) {
			String key = id.toString();
			if (hasNamespace ? key.startsWith(prefix)
				: key.startsWith(prefix) || id.getPath().startsWith(prefix)) {
				candidates.add(key);
			}
		}
		if (prefix.startsWith("#")) {
			String tagPrefix = prefix.substring(1);
			boolean tagHasNamespace = tagPrefix.indexOf(':') != -1;
			try {
				BuiltInRegistries.ENTITY_TYPE.getTags()
					.map(tag -> "#" + tag.key().location())
					.filter(tag -> {
						String key = tag.substring(1);
						return tagHasNamespace ? key.startsWith(tagPrefix)
							: key.startsWith(tagPrefix)
								|| key.substring(key.indexOf(':') + 1).startsWith(tagPrefix);
					})
					.sorted()
					.forEach(candidates::add);
			} catch (Exception | LinkageError ignored) {
				// 标签数据尚未加载时只保留 ID 补全。
			}
		}
		return candidates;
	}

	private void applyCompletion(EntityRow row, String value) {
		row.field.setValue(value);
		row.field.moveCursorToEnd(false);
		row.field.setTooltip(this.entityTooltip(value));
		if (row.index < this.entityDraft.size()) {
			this.entityDraft.set(row.index, value);
		}
	}

	private void cycleCompletion(int delta) {
		int size = this.completionCandidates.size();
		if (size == 0) {
			return;
		}
		this.completionIndex = ((this.completionIndex + delta) % size + size) % size;
		int visible = this.completionMenuRows > 0
			? this.completionMenuRows : Math.min(size, COMPLETION_MAX_ROWS);
		if (this.completionIndex < this.completionScroll) {
			this.completionScroll = this.completionIndex;
		} else if (this.completionIndex >= this.completionScroll + visible) {
			this.completionScroll = this.completionIndex - visible + 1;
		}
		if (this.completionRow != null) {
			this.applyCompletion(this.completionRow, this.completionCandidates.get(this.completionIndex));
		}
	}

	private void closeCompletion() {
		this.completionRow = null;
		this.completionCandidates = List.of();
		this.completionIndex = 0;
		this.completionScroll = 0;
		this.completionMenuRows = 0;
	}

	private void drawCompletion(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
		if (this.completionRow == null || this.completionCandidates.isEmpty()) {
			return;
		}
		EditBox field = this.completionRow.field;
		int visible = Math.min(this.completionCandidates.size(), COMPLETION_MAX_ROWS);
		int width = 80;
		for (String candidate : this.completionCandidates) {
			width = Math.max(width, this.font.width(candidate) + 8);
		}
		width = Math.min(width, Math.max(60, this.width - 8));
		int x = Math.min(Math.max(field.getX(), 4), this.width - 4 - width);
		int y = field.getY() + field.getHeight() + 2;
		if (y + visible * COMPLETION_ROW_HEIGHT + COMPLETION_PADDING > this.panelBottom - 4) {
			y = field.getY() - visible * COMPLETION_ROW_HEIGHT - 4;
		}
		y = Math.max(PANEL_TOP + 4, y);
		this.completionMenuX = x;
		this.completionMenuY = y;
		this.completionMenuWidth = width;
		this.completionMenuRows = visible;

		int left = x - COMPLETION_PADDING;
		int top = y - COMPLETION_PADDING;
		String hoveredFullText = null;
		gui.fill(left, top, x + width + COMPLETION_PADDING,
			y + visible * COMPLETION_ROW_HEIGHT + COMPLETION_PADDING, COMPLETION_BACKGROUND);
		for (int row = 0; row < visible; row++) {
			int index = this.completionScroll + row;
			if (index >= this.completionCandidates.size()) {
				break;
			}
			boolean selected = index == this.completionIndex;
			int rowTop = y + row * COMPLETION_ROW_HEIGHT;
			if (selected) {
				gui.fill(left, rowTop - 1, x + width + COMPLETION_PADDING,
					rowTop + COMPLETION_ROW_HEIGHT - 1, COMPLETION_HIGHLIGHT);
			}
			String candidate = this.completionCandidates.get(index);
			String text = this.fitText(candidate, width - 4);
			boolean truncated = !text.equals(candidate);
			if (truncated && mouseX >= left && mouseX <= x + width + COMPLETION_PADDING
				&& mouseY >= rowTop && mouseY < rowTop + COMPLETION_ROW_HEIGHT) {
				hoveredFullText = candidate;
			}
			gui.text(this.font, text, x + 2, rowTop + 1,
				selected ? COMPLETION_TEXT_HIGHLIGHT : COMPLETION_TEXT);
		}
		if (hoveredFullText != null) {
			gui.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(hoveredFullText)),
				mouseX, mouseY);
		}
	}

	private void save() {
		this.closeCompletion();
		this.commitEntityFields();
		String name = HighlightPresetCodec.sanitizeName(this.nameField.getValue());
		if (name.isEmpty()) {
			this.setStatus(Component.translatable("tweakify-mod.gui.highlight_preset.name_required"));
			this.setFocused(this.nameField);
			return;
		}
		List<String> entities = new ArrayList<>();
		int invalidIndex = -1;
		for (int index = 0; index < this.entityDraft.size(); index++) {
			String value = this.entityDraft.get(index).trim();
			if (value.isEmpty()) {
				continue;
			}
			String normalized = EntityHighlightMatcher.normalizeSelector(value);
			if (normalized == null) {
				invalidIndex = index;
				this.setStatus(Component.translatable(
					"tweakify-mod.gui.highlight_preset.entities_invalid", value));
				break;
			}
			if (!entities.contains(normalized)) {
				entities.add(normalized);
			}
		}
		if (invalidIndex >= 0) {
			this.focusEntity(invalidIndex);
			return;
		}
		this.onSave.accept(new HighlightPreset(
			name, this.enabled, this.style.code(), this.color.code(), entities));
		this.minecraft.setScreenAndShow(this.parent);
	}

	private void focusEntity(int index) {
		int visible = this.visibleEntityRows();
		int maxScroll = Math.max(0, this.entityDraft.size() - visible);
		if (index < this.entityScroll || index >= this.entityScroll + visible) {
			this.entityScroll = Math.max(0, Math.min(maxScroll, index));
		}
		this.focusEntityIndex = index;
		this.rebuildEntityRows();
	}

	private void setStatus(Component status) {
		this.status = status;
	}

	@Override
	public void extractPickerBackground(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
		// 选择器打开时只画背景：隐藏底部保存/取消，避免它们出现在选择器面板下方。
		this.pickerBackground = true;
		try {
			this.extractRenderState(gui, mouseX, mouseY, partialTick);
		} finally {
			this.pickerBackground = false;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
		// 面板放在 render state 起始处：普通打开与图形选择器把本界面作为背景绘制时都能看到。
		this.drawPanel(gui, this.panelLeft, PANEL_TOP, this.panelRight, this.panelBottom);
		gui.fill(this.contentLeft, SEPARATOR_1_Y, this.contentRight, SEPARATOR_1_Y + 1, SEPARATOR_COLOR);
		gui.fill(this.contentLeft, SEPARATOR_2_Y, this.contentRight, SEPARATOR_2_Y + 1, SEPARATOR_COLOR);

		if (this.saveButton != null) {
			this.saveButton.visible = !this.pickerBackground;
		}
		if (this.cancelButton != null) {
			this.cancelButton.visible = !this.pickerBackground;
		}
		try {
			super.extractRenderState(gui, mouseX, mouseY, partialTick);
		} finally {
			if (this.saveButton != null) {
				this.saveButton.visible = true;
			}
			if (this.cancelButton != null) {
				this.cancelButton.visible = true;
			}
		}
		this.drawEntityRowIcons(gui);

		String title = this.title.getString();
		String titleText = this.font.plainSubstrByWidth(title, this.width - 40);
		gui.text(this.font, titleText, (this.width - this.font.width(titleText)) / 2, 14, 0xFFFFFFFF, true);
		String nameLabel = Component.translatable("tweakify-mod.gui.highlight_preset.name").getString();
		gui.text(this.font, nameLabel, this.contentLeft, NAME_LABEL_Y, MUTED_COLOR, false);
		String styleLabel = Component.translatable("tweakify-mod.gui.highlight_preset.style").getString();
		gui.text(this.font, styleLabel, this.styleButtonX, STYLE_LABEL_Y, MUTED_COLOR, false);
		String colorLabel = Component.translatable("tweakify-mod.gui.highlight_preset.color").getString();
		gui.text(this.font, colorLabel, this.colorButtonX, STYLE_LABEL_Y, MUTED_COLOR, false);
		String entitiesLabel = Component.translatable("tweakify-mod.gui.highlight_preset.entities").getString();
		gui.text(this.font, entitiesLabel, this.contentLeft, ENTITY_LABEL_Y, MUTED_COLOR, false);
		String hint = Component.translatable("tweakify-mod.gui.highlight_preset.entities_hint").getString();
		int hintRight = this.entityAddButtonX - 8;
		int hintAvailable = hintRight - (this.contentLeft + this.font.width(entitiesLabel) + 8);
		if (hintAvailable > 20) {
			String hintText = this.font.plainSubstrByWidth(hint, hintAvailable);
			gui.text(this.font, hintText, hintRight - this.font.width(hintText),
				ENTITY_LABEL_Y, MUTED_COLOR, false);
		}

		if (this.entityDraft.isEmpty()) {
			String empty = this.font.plainSubstrByWidth(Component.translatable(
				"tweakify-mod.gui.highlight_preset.entity_empty").getString(), this.contentWidth);
			int y = ENTITY_LIST_TOP + (this.entityListBottom() - ENTITY_LIST_TOP) / 2 - 4;
			gui.text(this.font, empty, this.contentLeft + (this.contentWidth - this.font.width(empty)) / 2,
				y, MUTED_COLOR, false);
		} else if (this.entityDraft.size() > this.visibleEntityRows()) {
			String scrollHint = this.font.plainSubstrByWidth(Component.translatable(
				"tweakify-mod.gui.highlight_preset.entity_scroll_hint").getString(), this.contentWidth);
			gui.text(this.font, scrollHint, this.contentRight - this.font.width(scrollHint),
				this.entityListBottom() + 1, MUTED_COLOR, false);
		}

		for (EntityRow row : this.entityRows) {
			String value = row.field.getValue().trim();
			if (!value.isEmpty() && EntityHighlightMatcher.normalizeSelector(value) == null) {
				this.drawInvalidOutline(gui, row.field);
			}
		}

		if (!this.status.getString().isEmpty()) {
			gui.text(this.font, this.font.plainSubstrByWidth(this.status.getString(), this.contentWidth),
				this.contentLeft, this.height - 46, ERROR_COLOR, false);
		}
		this.drawCompletion(gui, mouseX, mouseY);
	}

	private void drawEntityRowIcons(GuiGraphicsExtractor gui) {
		for (EntityRow row : this.entityRows) {
			String value = row.field.getValue().trim();
			if (!value.equals(row.lastIconValue)) {
				row.lastIconValue = value;
				row.lastIcon = value.isEmpty() ? null
					: RegistryIndex.first(value, Set.of(RegistryIndex.Kind.ENTITY));
			}
			if (row.lastIcon != null) {
				gui.item(row.lastIcon.icon(), this.contentLeft, row.field.getY() + 2);
			}
		}
	}

	private Tooltip entityTooltip(String value) {
		String text = value == null ? "" : value.trim();
		return text.isEmpty() ? null : Tooltip.create(Component.literal(text));
	}

	private String fitText(String text, int maxWidth) {
		if (maxWidth <= 0) {
			return "";
		}
		if (this.font.width(text) <= maxWidth) {
			return text;
		}
		String ellipsis = "…";
		int available = Math.max(0, maxWidth - this.font.width(ellipsis));
		return this.font.plainSubstrByWidth(text, available) + ellipsis;
	}

	private void drawPanel(GuiGraphicsExtractor gui, int left, int top, int right, int bottom) {
		gui.fill(left, top, right, bottom, PANEL_BACKGROUND);
		gui.fill(left, top, right, top + 1, PANEL_BORDER);
		gui.fill(left, bottom - 1, right, bottom, PANEL_BORDER);
		gui.fill(left, top, left + 1, bottom, PANEL_BORDER);
		gui.fill(right - 1, top, right, bottom, PANEL_BORDER);
	}

	private void drawInvalidOutline(GuiGraphicsExtractor gui, EditBox field) {
		int left = field.getX() - 1;
		int top = field.getY() - 1;
		int right = field.getX() + field.getWidth() + 1;
		int bottom = field.getY() + field.getHeight() + 1;
		gui.fill(left, top, right, top + 1, ERROR_COLOR);
		gui.fill(left, bottom - 1, right, bottom, ERROR_COLOR);
		gui.fill(left, top, left + 1, bottom, ERROR_COLOR);
		gui.fill(right - 1, top, right, bottom, ERROR_COLOR);
	}

	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(this.parent);
	}
}
