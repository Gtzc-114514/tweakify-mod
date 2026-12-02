package com.gtzc.tweakify.client.state;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 资源包拖动排序的纯规则：起拖区域、插入槽位、预览位移与固定包夹紧。
 */
class ResourcePackDragRulesTest {
	// 显示下标 0 是标题行（高 13），资源包行高 36。
	private static final int[] ROW_TOPS = {0, 20, 56, 92, 128};
	private static final int[] ROW_BOTTOMS = {13, 56, 92, 128, 164};

	@Test
	void leftButtonUsesMouseCodeNotKeyboardArrowCode() {
		assertTrue(ResourcePackDragRules.isLeftButton(InputConstants.MOUSE_BUTTON_LEFT),
			"鼠标左键（26.3 编码为 1）必须被识别为左键");
		assertFalse(ResourcePackDragRules.isLeftButton(InputConstants.MOUSE_BUTTON_RIGHT));
		// 回归：26.3 的 MouseButtonEvent.isLeft() 实际比较键盘左方向键 80，
		// 之前用它做判定导致整个拖动功能完全没有效果。
		assertFalse(ResourcePackDragRules.isLeftButton(InputConstants.KEY_LEFT),
			"键盘左方向键不是鼠标左键");
	}

	@Test
	void startDragAvoidsVanillaIconZone() {
		// 条目内容左缘为 10（行左缘 8 + 内边距 2），图标区覆盖到 42。
		assertFalse(ResourcePackDragRules.canStartDrag(41.9, 10.0, 170.0),
			"行首 32 像素（含内边距）属于图标/选择按钮/上下箭头，不能起拖");
		assertTrue(ResourcePackDragRules.canStartDrag(42.0, 10.0, 170.0));
		assertTrue(ResourcePackDragRules.canStartDrag(169.9, 10.0, 170.0));
		assertFalse(ResourcePackDragRules.canStartDrag(170.0, 10.0, 170.0),
			"行右边界之外不能起拖");
	}

	@Test
	void targetIndexUsesVisibleRowBounds() {
		assertEquals(1, ResourcePackDragRules.targetIndex(5.0, ROW_TOPS, ROW_BOTTOMS),
			"高于第一行时插到第一行");
		assertEquals(1, ResourcePackDragRules.targetIndex(55.9, ROW_TOPS, ROW_BOTTOMS));
		assertEquals(2, ResourcePackDragRules.targetIndex(56.0, ROW_TOPS, ROW_BOTTOMS),
			"行底边属于下一行");
		assertEquals(3, ResourcePackDragRules.targetIndex(100.0, ROW_TOPS, ROW_BOTTOMS));
		assertEquals(4, ResourcePackDragRules.targetIndex(999.0, ROW_TOPS, ROW_BOTTOMS),
			"低于最后一行时插到最后一行");
	}

	@Test
	void previewShiftsCrossedRowsOnly() {
		// 向下拖：被跨过的行整体上移一格，范围外的行不动。
		assertEquals(2, ResourcePackDragRules.previewIndex(3, 2, 4));
		assertEquals(3, ResourcePackDragRules.previewIndex(4, 2, 4));
		assertEquals(5, ResourcePackDragRules.previewIndex(5, 2, 4));
		assertEquals(1, ResourcePackDragRules.previewIndex(1, 2, 4));
		// 向上拖：被跨过的行整体下移一格。
		assertEquals(3, ResourcePackDragRules.previewIndex(2, 4, 2));
		assertEquals(4, ResourcePackDragRules.previewIndex(3, 4, 2));
		assertEquals(5, ResourcePackDragRules.previewIndex(5, 4, 2));
		// 原位不动。
		assertEquals(3, ResourcePackDragRules.previewIndex(3, 3, 3));
		assertEquals(1, ResourcePackDragRules.previewIndex(1, 3, 3));
	}

	@Test
	void targetClampsBeforeFixedPacks() {
		// 第一个固定位置行是 5：最多插到 4。
		assertEquals(4, ResourcePackDragRules.clampTarget(9, 5, 8));
		assertEquals(1, ResourcePackDragRules.clampTarget(0, 5, 8));
		// 没有固定位置行时按资源包数量夹紧。
		assertEquals(7, ResourcePackDragRules.clampTarget(7, -1, 7));
		assertEquals(6, ResourcePackDragRules.clampTarget(99, -1, 6));
		// 只有标题行时仍返回合法下标 1。
		assertEquals(1, ResourcePackDragRules.clampTarget(5, -1, 0));
	}
}
