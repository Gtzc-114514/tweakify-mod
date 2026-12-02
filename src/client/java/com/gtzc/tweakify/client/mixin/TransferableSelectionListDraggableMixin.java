package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.MovablePackEntry;
import com.gtzc.tweakify.client.state.ResourcePackDragRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/**
 * 可拖动资源包：资源包界面的两个列表都支持按住条目拖动排序。
 *
 * <p>交互与上游 draggable_lists 一致：拖动中只做视觉预览（被拖行画在指针下、
 * 其它行按目标槽位临时平移），松手时才一次性重排模型并复用原版
 * {@code onListChanged → updateList} 完成刷新与焦点恢复。
 *
 * <p>26.3 的 {@code MouseButtonEvent.isLeft()} 判断的是<b>键盘左方向键</b>
 *（{@code InputConstants.KEY_LEFT = 80}），鼠标左键编码是 {@code MOUSE_BUTTON_LEFT = 1}。
 * 这里统一用 {@link ResourcePackDragRules#isLeftButton(int)}，否则所有鼠标拖动都会被
 * 当成“非左键”直接放行，功能完全没有效果。
 *
 * <p>「已选择」列表的重排会写回最终顺序；「可用」列表的拖动只影响本次界面显示，
 * 与原版刷新（重新扫描资源包）前的行为一致。固定位置的原版包不可拖动；
 * 搜索框有关键词时同样可拖动：落点按可见行换算成模型下标再提交。
 */
@Mixin(TransferableSelectionList.class)
public abstract class TransferableSelectionListDraggableMixin
		extends AbstractSelectionList<TransferableSelectionList.Entry> {
	// 边缘自动滚动的触发边距与速度：与上游 draggable_lists 一致，约 200 像素/秒。
	@Unique
	private static final int TWEAKIFY$EDGE_MARGIN = 8;
	@Unique
	private static final double TWEAKIFY$EDGE_SCROLL_DIVISOR = 5.0;

	// 起拖最小位移：单击/双击时行内微小抖动不应闪出拖动预览。
	@Unique
	private static final double TWEAKIFY$MIN_DRAG_DISTANCE = 3.0;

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
	// 最近一次拖动事件的指针 y：边缘自动滚动在渲染帧里推进，需要记住指针位置。
	@Unique
	private double tweakify$dragMouseY;
	// 边缘自动滚动的计时起点与起始滚动位置；0 表示当前没有在边缘悬停。
	@Unique
	private long tweakify$edgeScrollStartMillis;
	@Unique
	private double tweakify$edgeScrollOrigin;
	// 按下点：拖动判定必须基于按下位置而不是首个拖拽事件的位置，
	// 否则按在滚动条/图标区后指针移出一点点就会被误判成拖动。
	@Unique
	private TransferableSelectionList.Entry tweakify$pressEntry;
	@Unique
	private double tweakify$pressX;
	@Unique
	private double tweakify$pressY;

	// Mixin 类必须能通过编译：运行时不会调用这个构造器（目标类构造器不会被替换）。
	private TransferableSelectionListDraggableMixin(Minecraft minecraft, int width, int height, int top, int bottom) {
		super(minecraft, width, height, top, bottom);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ResourcePackDragRules.isLeftButton(event.button())) {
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
		if (this.tweakify$draggedEntry != null && !this.tweakify$dragEntryAlive()) {
			// 拖动中列表被外部重建（如按住拖又按了上下移动键）：旧条目已失效，放弃本次拖动。
			this.tweakify$clearDrag();
		}
		if (this.tweakify$draggedEntry != null) {
			this.tweakify$dragMouseY = event.y();
			this.tweakify$updateTarget(event.y());
			return true;
		}
		if (!ResourcePackDragRules.isLeftButton(event.button())
			|| !this.tweakify$beginDrag(event.x(), event.y())) {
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
		if (!ResourcePackDragRules.isLeftButton(event.button())) {
			return true;
		}
		if (!this.tweakify$dragEntryAlive()) {
			this.tweakify$clearDrag();
			return super.mouseReleased(event);
		}
		// 用松手坐标重新采样落点：最后一次拖拽事件与松手位置可能不同，
		// 否则会出现“看着拖到了另一行，松手后顺序不变/差一行”。
		this.tweakify$updateTarget(event.y());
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
			int modelTarget = this.tweakify$modelIndexAt(target);
			if (pack instanceof MovablePackEntry movable && modelTarget >= 0) {
				movable.tweakify$moveTo(modelTarget);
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
		if (this.tweakify$draggedEntry != null && !this.tweakify$dragEntryAlive()) {
			this.tweakify$clearDrag();
		}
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
		return TweakifyMod.config().general.draggableResourcePacks;
	}

	// 拖动中的条目仍属于当前 children：列表被外部重建后旧条目失效。
	@Unique
	private boolean tweakify$dragEntryAlive() {
		return this.tweakify$draggedEntry != null
			&& this.children().indexOf(this.tweakify$draggedEntry) >= 0;
	}

	// 可见落点 → 模型下标：取该行资源包在所属模型列表中的真实位置。
	// 搜索过滤时可见下标与模型下标不再一一对应，必须按目标条目换算。
	@Unique
	private int tweakify$modelIndexAt(int displayIndex) {
		List<TransferableSelectionList.Entry> entries = this.children();
		if (displayIndex < 1 || displayIndex >= entries.size()) {
			return -1;
		}
		if (entries.get(displayIndex) instanceof TransferableSelectionList.PackEntry targetEntry) {
			PackSelectionModel.Entry targetPack =
				((TransferableSelectionListPackEntryAccessor) targetEntry).tweakify$getPack();
			if (targetPack instanceof MovablePackEntry target) {
				return target.tweakify$modelIndex();
			}
		}
		return -1;
	}

	@Unique
	private boolean tweakify$beginDrag(double mouseX, double mouseY) {
		TransferableSelectionList.Entry pressed = this.tweakify$pressEntry;
		if (pressed == null) {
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
		// 两个列表都可重排各自的内容；固定位置的原版包仍不可拖动。
		PackSelectionModel.Entry pack =
			((TransferableSelectionListPackEntryAccessor) packEntry).tweakify$getPack();
		if (pack.isFixedPosition()) {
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
