package com.gtzc.tweakify.client.state;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * 资源包拖动排序的纯计算规则：起拖区域、插入槽位与预览位移。
 *
 * <p>列表行的显示下标 0 是标题行（"已选择"/"可用"），资源包从 1 开始；
 * 固定位置的包（原版包）始终排在末尾，不能拖动也不能被挤到后面。
 * 这里只做下标与坐标运算，不读取 Minecraft 状态，方便单测。
 */
public final class ResourcePackDragRules {
	// 行首 32 像素（自条目内容左缘起）是原版图标/选择按钮/上下移动箭头的点击区：
	// 从这里起拖会和原版点击冲突。
	public static final int ICON_ZONE_WIDTH = 32;

	private ResourcePackDragRules() {
	}

	// 鼠标左键判定：26.3 的 MOUSE_BUTTON_LEFT = 1。
	// 不能用 MouseButtonEvent.isLeft()：它比较的是键盘左方向键（KEY_LEFT = 80），
	// 对鼠标事件永远返回 false，会让拖动逻辑完全不生效。
	public static boolean isLeftButton(int button) {
		return button == InputConstants.MOUSE_BUTTON_LEFT;
	}

	// 只有落在行内、且避开左侧图标区的位置才能起拖。
	// contentLeft 为条目内容左缘（图标起点，比行左缘多出条目内边距）。
	public static boolean canStartDrag(double mouseX, double contentLeft, double rowRight) {
		return mouseX >= contentLeft + ICON_ZONE_WIDTH && mouseX < rowRight;
	}

	// 鼠标 y 落在哪个可见行上：rows 以显示下标为索引（0 号标题行不参与），
	// 高于第一行时取第一行，低于最后一行时取最后一行。
	public static int targetIndex(double mouseY, int[] rowTops, int[] rowBottoms) {
		int last = Math.min(rowTops.length, rowBottoms.length) - 1;
		if (last < 1) {
			return 1;
		}
		for (int index = 1; index <= last; index++) {
			if (mouseY < rowBottoms[index]) {
				return index;
			}
		}
		return last;
	}

	// 拖动预览：行 index 在拖到 target 时应显示的槽位。
	// 向上拖时被跨过的行整体下移一格，向下拖时整体上移一格；被拖行自身不参与绘制。
	public static int previewIndex(int index, int draggingIndex, int targetIndex) {
		if (index == draggingIndex) {
			return targetIndex;
		}
		if (draggingIndex < targetIndex) {
			return index > draggingIndex && index <= targetIndex ? index - 1 : index;
		}
		if (draggingIndex > targetIndex) {
			return index >= targetIndex && index < draggingIndex ? index + 1 : index;
		}
		return index;
	}

	// 插入槽位夹到可拖动范围内：firstFixedIndex 为第一个固定位置行的显示下标
	//（没有固定行时传 -1），资源包不能插到它或它后面。
	public static int clampTarget(int target, int firstFixedIndex, int entryCount) {
		int lastMovable = firstFixedIndex > 0 ? firstFixedIndex - 1 : entryCount;
		lastMovable = Math.max(1, lastMovable);
		return Math.max(1, Math.min(lastMovable, target));
	}
}
