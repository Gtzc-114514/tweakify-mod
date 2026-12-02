package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.MovablePackEntry;
import com.gtzc.tweakify.client.state.ResourcePackDragRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/**
 * 可拖动资源包：在「已选择」列表里按住条目拖动排序。
 *
 * <p>交互与原版一致地分工——图标/选择按钮/上下移动箭头仍由原版点击处理，
 * 从条目名称/说明区域起拖才由本 Mixin 接管。拖动过程中只做视觉预览：
 * 被拖行改画在指针下，其它行按目标槽位临时平移；松手时才调用
 * {@link MovablePackEntry#tweakify$moveTo(int)} 一次性重排模型并刷新列表。
 *
 * <p>两个列表共用同一个类，只对「已选择」条目生效（{@code isSelected}），
 * 且搜索框有关键词时暂不接管：过滤后的显示下标与模型下标不再一一对应。
 */
@Mixin(TransferableSelectionList.class)
public abstract class TransferableSelectionListDraggableMixin
		extends AbstractSelectionList<TransferableSelectionList.Entry> {
	// 边缘自动滚动的触发边距与速度：与上游 draggable_lists 一致，约 200 像素/秒。
	@Unique
	private static final int TWEAKIFY$EDGE_MARGIN = 8;
	@Unique
	private static final double TWEAKIFY$EDGE_SCROLL_DIVISOR = 5.0;

	@Shadow
	@Final
	private PackSelectionScreen screen;

	// 当前被拖动的行；null 表示没有拖动。
	@Unique
	private TransferableSelectionList.PackEntry tweakify$draggedEntry;
	@Unique
	private int tweakify$dragSourceIndex = -1;
	@Unique
	private int tweakify$dragTargetIndex = -1;
	// 指针相对被拖行左上角的偏移：浮动预览始终贴着抓取点。
	@Unique
	private double tweakify$grabOffsetX;
	@Unique
	private double tweakify$grabOffsetY;
	// 边缘自动滚动的计时起点与起始滚动位置；0 表示当前没有在边缘悬停。
	@Unique
	private long tweakify$edgeScrollStartMillis;
	@Unique
	private double tweakify$edgeScrollOrigin;
	// 最近一次拖动事件的指针 y：边缘自动滚动在渲染帧里推进，需要记住指针位置。
	@Unique
	private double tweakify$dragMouseY;
	// 按下点：拖动判定必须基于按下位置而不是首个拖拽事件的位置，
	// 否则按在滚动条/图标区后指针移出一点点就会被误判成拖动。
	@Unique
	private TransferableSelectionList.Entry tweakify$pressEntry;
	@Unique
	private double tweakify$pressX;
	@Unique
	private double tweakify$pressY;

	// 起拖最小位移：单击/双击时行内微小抖动不应闪出拖动预览。
	@Unique
	private static final double TWEAKIFY$MIN_DRAG_DISTANCE = 3.0;

	// Mixin 类必须能通过编译：运行时不会调用这个构造器（目标类构造器不会被替换）。
	private TransferableSelectionListDraggableMixin(Minecraft minecraft, int width, int height, int top, int bottom) {
		super(minecraft, width, height, top, bottom);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.isLeft()) {
			// 只记录按下点，点击结果完全交给原版：图标/选择按钮/上下箭头不受影响。
			this.tweakify$pressEntry = this.getEntryAtPosition(event.x(), event.y());
			this.tweakify$pressX = event.x();
			this.tweakify$pressY = event.y();
		} else {
			this.tweakify$pressEntry = null;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (!this.tweakify$dragEnabled()) {
			return super.mouseDragged(event, dragX, dragY);
		}
		if (this.tweakify$draggedEntry != null) {
			this.tweakify$dragMouseY = event.y();
			this.tweakify$updateTarget(event.y());
			return true;
		}
		if (!event.isLeft() || !this.tweakify$beginDrag(event.x(), event.y())) {
			return super.mouseDragged(event, dragX, dragY);
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (this.tweakify$draggedEntry == null) {
			this.tweakify$pressEntry = null;
			return super.mouseReleased(event);
		}
		// 只认左键松手：拖动期间按到其它键并释放不应结束当前拖动。
		if (!event.isLeft()) {
			return true;
		}
		TransferableSelectionList.PackEntry dragged = this.tweakify$draggedEntry;
		int source = this.tweakify$dragSourceIndex;
		int target = this.tweakify$dragTargetIndex;
		this.tweakify$clearDrag();
		// 先让原版复位 dragging/scrolling 并转发给 focused 子项，再提交重排：
		// 保持输入状态契约，避免拖动结束后列表仍处于 dragging。
		super.mouseReleased(event);
		if (target >= 1 && target != source) {
			PackSelectionModel.Entry pack =
				((TransferableSelectionListPackEntryAccessor) dragged).tweakify$getPack();
			if (pack instanceof MovablePackEntry movable) {
				// 显示下标 0 是标题行，模型列表从 0 开始。
				movable.tweakify$moveTo(target - 1);
			}
		}
		return true;
	}

	// 拖动中锁定滚轮：否则目标行会在指针下跳走，松手位置与预览不一致。
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.tweakify$draggedEntry != null) {
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	// 拖动中按目标槽位临时平移其它行，形成“插入位置”预览；被拖行改画在指针上。
	@Override
	protected void extractListItems(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (this.tweakify$draggedEntry == null) {
			super.extractListItems(graphics, mouseX, mouseY, partialTick);
			return;
		}
		List<TransferableSelectionList.Entry> entries = this.children();
		int source = this.tweakify$dragSourceIndex;
		int target = this.tweakify$dragTargetIndex;
		for (int index = 0; index < entries.size(); index++) {
			TransferableSelectionList.Entry entry = entries.get(index);
			if (index == source) {
				continue;
			}
			int visualIndex = ResourcePackDragRules.previewIndex(index, source, target);
			boolean displaced = visualIndex != index;
			int originalY = entry.getY();
			if (displaced) {
				entry.setY(this.getRowTop(visualIndex));
			}
			try {
				if (entry.getY() + entry.getHeight() >= this.getY() && entry.getY() <= this.getBottom()) {
					this.extractItem(graphics, mouseX, mouseY, partialTick, entry);
				}
			} finally {
				if (displaced) {
					entry.setY(originalY);
				}
			}
		}
	}

	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean dragging = this.tweakify$draggedEntry != null;
		if (dragging) {
			this.tweakify$advanceEdgeScroll();
		}
		// 拖动中行位置是临时平移的，原版按未平移坐标算出的 hovered 会落到错行：
		// 传列表外坐标禁用悬停高亮，由浮动条目自身承担拖动反馈。
		super.extractWidgetRenderState(graphics, dragging ? -1 : mouseX, dragging ? -1 : mouseY, partialTick);
		this.tweakify$renderDraggedEntry(graphics, mouseX, mouseY, partialTick);
	}

	@Unique
	private boolean tweakify$dragEnabled() {
		return TweakifyMod.config().general.draggableResourcePacks && this.tweakify$searchEmpty();
	}

	// 搜索过滤生效时显示下标与模型下标不再一一对应，暂不接管拖动。
	@Unique
	private boolean tweakify$searchEmpty() {
		if (this.screen == null) {
			return true;
		}
		EditBox search = ((PackSelectionScreenAccessor) (Object) this.screen).tweakify$getSearch();
		return search == null || search.getValue().isEmpty();
	}

	@Unique
	private boolean tweakify$beginDrag(double mouseX, double mouseY) {
		TransferableSelectionList.Entry pressed = this.tweakify$pressEntry;
		// 必须仍是按下时的那一行：高轮询鼠标一帧内跨行时不能拖起另一行的包。
		if (pressed == null || pressed != this.getEntryAtPosition(mouseX, mouseY)) {
			return false;
		}
		if (Math.abs(mouseX - this.tweakify$pressX) + Math.abs(mouseY - this.tweakify$pressY)
			< TWEAKIFY$MIN_DRAG_DISTANCE) {
			return false;
		}
		if (!this.isMouseOver(mouseX, mouseY) || this.isOverScrollbar(mouseX, mouseY)) {
			return false;
		}
		if (!(pressed instanceof TransferableSelectionList.PackEntry packEntry)) {
			return false;
		}
		// 行首 32 像素（含条目内边距）是图标/选择按钮/上下箭头，起拖必须从右侧的名称/说明区开始。
		// 用按下点判定：按在滚动条/图标区后指针划入行内不应开始拖动。也排除按在滚动条上的拖动。
		if (!ResourcePackDragRules.canStartDrag(this.tweakify$pressX, packEntry.getContentX(), this.getRowRight())) {
			return false;
		}
		PackSelectionModel.Entry pack =
			((TransferableSelectionListPackEntryAccessor) packEntry).tweakify$getPack();
		// 只拖「已选择」列表里的普通资源包：未选择列表与固定位置的原版包不参与排序。
		if (!pack.isSelected() || pack.isFixedPosition()) {
			return false;
		}
		int index = this.children().indexOf(packEntry);
		if (index < 1) {
			return false;
		}
		this.tweakify$draggedEntry = packEntry;
		this.tweakify$dragSourceIndex = index;
		this.tweakify$dragTargetIndex = index;
		this.tweakify$grabOffsetX = packEntry.getX() - mouseX;
		this.tweakify$grabOffsetY = packEntry.getY() - mouseY;
		this.tweakify$dragMouseY = mouseY;
		this.tweakify$edgeScrollStartMillis = 0L;
		return true;
	}

	@Unique
	private void tweakify$updateTarget(double mouseY) {
		List<TransferableSelectionList.Entry> entries = this.children();
		int[] rowTops = new int[entries.size()];
		int[] rowBottoms = new int[entries.size()];
		for (int index = 1; index < entries.size(); index++) {
			rowTops[index] = this.getRowTop(index);
			rowBottoms[index] = this.getRowBottom(index);
		}
		int target = ResourcePackDragRules.targetIndex(mouseY, rowTops, rowBottoms);
		this.tweakify$dragTargetIndex = ResourcePackDragRules.clampTarget(
			target, this.tweakify$firstFixedIndex(), entries.size() - 1);
	}

	// 固定位置的包（原版包）排在最下面：返回第一个固定位置行的显示下标，没有则返回 -1。
	@Unique
	private int tweakify$firstFixedIndex() {
		List<TransferableSelectionList.Entry> entries = this.children();
		for (int index = 1; index < entries.size(); index++) {
			if (entries.get(index) instanceof TransferableSelectionList.PackEntry packEntry
				&& ((TransferableSelectionListPackEntryAccessor) packEntry)
					.tweakify$getPack().isFixedPosition()) {
				return index;
			}
		}
		return -1;
	}

	// 指针拖出列表上下边缘时自动滚动：以固定速度推进，并立即用新行位置重算目标槽位。
	@Unique
	private void tweakify$advanceEdgeScroll() {
		if (this.tweakify$draggedEntry == null) {
			return;
		}
		int top = this.getY() + TWEAKIFY$EDGE_MARGIN;
		int bottom = this.getBottom() - TWEAKIFY$EDGE_MARGIN;
		double mouseY = this.tweakify$dragMouseY;
		if (mouseY >= top && mouseY <= bottom) {
			this.tweakify$edgeScrollStartMillis = 0L;
			return;
		}
		long now = Util.getMillis();
		if (this.tweakify$edgeScrollStartMillis == 0L) {
			this.tweakify$edgeScrollStartMillis = now;
			this.tweakify$edgeScrollOrigin = this.scrollAmount();
			return;
		}
		double pixels = (now - this.tweakify$edgeScrollStartMillis) / TWEAKIFY$EDGE_SCROLL_DIVISOR;
		double delta = mouseY < top ? -pixels : pixels;
		this.setScrollAmount(this.tweakify$edgeScrollOrigin + delta);
		this.tweakify$updateTarget(mouseY);
	}

	// 浮动条目：画在指针抓取位置，并临时把条目坐标挪过去复用原版行渲染。
	@Unique
	private void tweakify$renderDraggedEntry(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick) {
		TransferableSelectionList.PackEntry dragged = this.tweakify$draggedEntry;
		if (dragged == null) {
			return;
		}
		int width = dragged.getWidth();
		int height = dragged.getHeight();
		int x = Mth.floor(mouseX + this.tweakify$grabOffsetX);
		int y = Mth.floor(mouseY + this.tweakify$grabOffsetY);
		x = Mth.clamp(x, this.getRowLeft(), Math.max(this.getRowLeft(), this.getRowRight() - width));
		y = Mth.clamp(y, this.getY(), Math.max(this.getY(), this.getBottom() - height));
		int originalX = dragged.getX();
		int originalY = dragged.getY();
		try {
			graphics.fill(x - 1, y - 1, x + width - 1, y + height + 1,
				ARGB.color(96, 191, 191, 191));
			dragged.setX(x);
			dragged.setY(y);
			// 指针坐标传列表外，避免浮动行误触发悬停高亮。
			dragged.extractContent(graphics, -1, -1, false, partialTick);
		} finally {
			dragged.setX(originalX);
			dragged.setY(originalY);
		}
	}

	@Unique
	private void tweakify$clearDrag() {
		this.tweakify$draggedEntry = null;
		this.tweakify$dragSourceIndex = -1;
		this.tweakify$dragTargetIndex = -1;
		this.tweakify$edgeScrollStartMillis = 0L;
		this.tweakify$dragMouseY = 0.0;
		this.tweakify$pressEntry = null;
	}
}
