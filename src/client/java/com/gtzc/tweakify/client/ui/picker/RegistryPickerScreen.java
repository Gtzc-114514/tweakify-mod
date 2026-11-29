package com.gtzc.tweakify.client.ui.picker;

import com.gtzc.tweakify.TweakifyMod;
import com.mojang.blaze3d.platform.InputConstants;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.GuiListBase;
import fi.dy.masa.malilib.gui.GuiTextFieldGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetListBase;
import fi.dy.masa.malilib.gui.widgets.WidgetListEntryBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 图形化条目选择器：按注册表 ID、译名或 @命名空间 搜索物品/方块/实体/流体，
 * 悬停显示名称与原版物品提示框中的 ID，点击格子直接选中并返回。
 *
 * <p>实体条目默认渲染模型预览（可在「通用」中关闭并改用物品图标）；
 * 选择只返回条目 ID，由调用方写回当前编辑行，选择器本身不保存配置。
 */
public final class RegistryPickerScreen extends GuiListBase<RegistryPickerScreen.Row, RegistryPickerScreen.RowWidget,
		RegistryPickerScreen.Grid> {
	private static final int CELL = 20;
	private static final int PANEL_MAX_WIDTH = 320;
	private static final int HEADER_HEIGHT = 42;

	private final Set<RegistryIndex.Kind> kinds;
	private final Predicate<RegistryIndex.Entry> allowed;
	private final Consumer<RegistryIndex.Entry> single;

	private int panelLeft;
	private int panelTop;
	private int panelWidth;
	private int panelHeight;
	private String query = "";
	private RegistryIndex.Entry hovered;
	private ClientLevel previewLevel;
	private final Map<String, Optional<LivingEntity>> entityPreviews = new HashMap<>();

	public record Row(RegistryIndex.Kind heading, List<RegistryIndex.Entry> cells) {
	}

	public static void openSingle(Screen parent, Set<RegistryIndex.Kind> kinds,
			Consumer<RegistryIndex.Entry> selected) {
		GuiBase.openGui(new RegistryPickerScreen(parent, kinds, entry -> true, selected));
	}

	private RegistryPickerScreen(Screen parent, Set<RegistryIndex.Kind> kinds,
			Predicate<RegistryIndex.Entry> allowed, Consumer<RegistryIndex.Entry> single) {
		super(0, 0);
		this.setParent(parent);
		this.kinds = Set.copyOf(kinds);
		this.allowed = allowed;
		this.single = single;
		this.title = StringUtils.translate("tweakify-mod.gui.picker.title");
	}

	@Override
	public void initGui() {
		this.panelWidth = Math.min(PANEL_MAX_WIDTH, Math.max(80, this.width - 12));
		this.panelHeight = Math.max(76, this.height - 90);
		this.panelLeft = (this.width - this.panelWidth) / 2;
		this.panelTop = (this.height - this.panelHeight) / 2;
		if (this.height < 166) {
			this.panelHeight = Math.max(48, this.height - 12);
			this.panelTop = (this.height - this.panelHeight) / 2;
		}
		this.reCreateListWidget();
		super.initGui();
		GuiTextFieldGeneric search = new GuiTextFieldGeneric(this.panelLeft + 10, this.panelTop + 20,
			this.panelWidth - 22, 16, this.font);
		search.setValue(this.query);
		this.addTextField(search, field -> {
			this.query = field.getValue();
			this.getListWidget().resetScrollbarPosition();
			this.getListWidget().refreshEntries();
			return false;
		});
	}

	@Override
	protected int getBrowserWidth() {
		return this.panelWidth - 14;
	}

	@Override
	protected int getBrowserHeight() {
		return Math.max(1, this.panelHeight - 46);
	}

	@Override
	protected Grid createListWidget(int x, int y) {
		return new Grid(this.panelLeft + 10, this.panelTop + HEADER_HEIGHT, this.getBrowserWidth(),
			this.getBrowserHeight());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float ticks) {
		this.hovered = null;
		if (this.getParent() != null) {
			this.getParent().extractRenderState(ctx, -1, -1, ticks);
		}
		super.extractRenderState(ctx, mouseX, mouseY, ticks);
		if (this.hovered != null) {
			List<Component> tooltip = List.of(Component.literal(this.hovered.name()),
				Component.literal(this.hovered.id()).withStyle(ChatFormatting.DARK_GRAY));
			ctx.setComponentTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
		}
	}

	@Override
	protected void drawScreenBackground(GuiContext ctx, int mouseX, int mouseY) {
		RenderUtils.drawOutlinedBox(ctx, this.panelLeft, this.panelTop, this.panelWidth, this.panelHeight,
			0xFF000000, 0xFF999999);
	}

	@Override
	protected void drawTitle(GuiContext ctx, int mouseX, int mouseY, float ticks) {
		this.drawStringWithShadow(ctx, this.title, this.panelLeft + 10, this.panelTop + 6, 0xFFFFFFFF);
	}

	// 实体模型预览：只在进入世界后可用，无法创建实体时退回物品图标。
	private boolean renderEntityPreview(GuiContext graphics, RegistryIndex.Entry entry, int x, int y) {
		if (entry.kind() != RegistryIndex.Kind.ENTITY
			|| !TweakifyMod.config().general.registryPickerEntityModels) {
			return false;
		}
		ClientLevel level = Minecraft.getInstance().level;
		if (level != this.previewLevel) {
			this.entityPreviews.clear();
			this.previewLevel = level;
		}
		if (level == null) {
			return false;
		}
		LivingEntity entity = this.entityPreviews.computeIfAbsent(entry.id(), key -> BuiltInRegistries.ENTITY_TYPE
			.getOptional(Identifier.parse(key))
			.map(type -> type.create(level, EntitySpawnReason.COMMAND))
			.filter(LivingEntity.class::isInstance)
			.map(LivingEntity.class::cast)
			.map(preview -> {
				// 物品栏实体渲染按实体 ID 取物品模型；预览实体不进入世界，使用负数 ID。
				preview.setId(-this.entityPreviews.size() - 1);
				return preview;
			})).orElse(null);
		if (entity == null) {
			return false;
		}
		float extent = Math.max(entity.getBbWidth(), entity.getBbHeight());
		int scale = Math.max(1, Math.round((CELL - 4) / Math.max(0.8F, extent)));
		InventoryScreen.extractEntityInInventoryFollowsMouse(graphics.getGuiGraphics(), x, y, x + CELL, y + CELL,
			scale, 0.0F, x + CELL * 3.0F, y + CELL * 0.2F, entity);
		return true;
	}

	private void choose(RegistryIndex.Entry entry) {
		this.single.accept(entry);
		GuiBase.openGui(this.getParent());
	}

	// 按注册表分组、每组按格子宽度分行的列表。
	public final class Grid extends WidgetListBase<Row, RowWidget> {
		Grid(int x, int y, int width, int height) {
			super(x, y, width, height, null);
			this.browserEntryHeight = CELL;
			this.shouldSortList = false;
		}

		@Override
		protected Collection<Row> getAllEntries() {
			List<RegistryIndex.Entry> entries = RegistryIndex.search(kinds, query, allowed);
			int columns = Math.max(1, (this.browserEntryWidth - 2) / CELL);
			List<Row> rows = new ArrayList<>();
			for (RegistryIndex.Kind kind : RegistryIndex.Kind.values()) {
				List<RegistryIndex.Entry> group = entries.stream()
					.filter(entry -> entry.kind() == kind)
					.toList();
				if (group.isEmpty()) {
					continue;
				}
				rows.add(new Row(kind, List.of()));
				for (int index = 0; index < group.size(); index += columns) {
					rows.add(new Row(null, List.copyOf(group.subList(index,
						Math.min(index + columns, group.size())))));
				}
			}
			return rows;
		}

		@Override
		protected RowWidget createListEntryWidget(int x, int y, int index, boolean odd, Row row) {
			return new RowWidget(x, y, this.browserEntryWidth, CELL, index, row);
		}
	}

	public final class RowWidget extends WidgetListEntryBase<Row> {
		RowWidget(int x, int y, int width, int height, int index, Row row) {
			super(x, y, width, height, row, index);
		}

		private RegistryIndex.Entry at(double mouseX, double mouseY) {
			if (this.entry == null || this.entry.heading() != null
				|| mouseY < this.y || mouseY >= this.y + CELL || mouseX < this.x) {
				return null;
			}
			int index = (int) (mouseX - this.x) / CELL;
			return index < this.entry.cells().size() ? this.entry.cells().get(index) : null;
		}

		@Override
		protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick) {
			if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
				return false;
			}
			RegistryIndex.Entry candidate = this.at(click.x(), click.y());
			if (candidate == null) {
				return false;
			}
			RegistryPickerScreen.this.choose(candidate);
			return true;
		}

		@Override
		public void render(GuiContext ctx, int mouseX, int mouseY, boolean selected) {
			if (this.entry == null) {
				return;
			}
			if (this.entry.heading() != null) {
				String text = StringUtils.translate("tweakify-mod.gui.picker.kind."
					+ this.entry.heading().name().toLowerCase(Locale.ROOT));
				int start = this.x + RegistryPickerScreen.this.getStringWidth(text) + 8;
				RegistryPickerScreen.this.drawString(ctx, text, this.x + 2, this.y + 5, 0xFFBBBBBB);
				if (start < this.x + this.width - 2) {
					RenderUtils.drawRect(ctx, start, this.y + 10, this.x + this.width - start - 2, 1, 0xFF555555);
				}
				return;
			}
			RegistryIndex.Entry underMouse = mouseY >= RegistryPickerScreen.this.panelTop + HEADER_HEIGHT
				&& mouseY < RegistryPickerScreen.this.panelTop + HEADER_HEIGHT
					+ RegistryPickerScreen.this.getBrowserHeight()
				? this.at(mouseX, mouseY) : null;
			if (underMouse != null) {
				RegistryPickerScreen.this.hovered = underMouse;
			}
			int index = 0;
			for (RegistryIndex.Entry entry : this.entry.cells()) {
				int cellX = this.x + CELL * index++;
				if (entry == underMouse) {
					RenderUtils.drawRect(ctx, cellX, this.y, CELL, CELL, 0x50FFFFFF);
				}
				if (!RegistryPickerScreen.this.renderEntityPreview(ctx, entry, cellX, this.y)) {
					ctx.renderItem(entry.icon(), cellX + 2, this.y + 2);
				}
			}
		}
	}
}
