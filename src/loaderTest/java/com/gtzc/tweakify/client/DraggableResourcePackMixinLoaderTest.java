package com.gtzc.tweakify.client;

import com.gtzc.tweakify.client.mixin.TransferableSelectionListPackEntryAccessor;
import com.gtzc.tweakify.client.state.MovablePackEntry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 资源包拖动 Mixin 的织入哨兵。
 *
 * <p>目标类自身没有声明这些方法/接口：只有 Mixin 成功合并后，
 * {@code getDeclaredMethod} 与接口判定才会成立；
 * 若软覆盖被 Mixin 丢弃，构建期就能发现而不是等到实机拖动时才发现没有反应。
 */
class DraggableResourcePackMixinLoaderTest {
	@Test
	void draggableListMethodsAreMerged() throws Exception {
		Method listItems = TransferableSelectionList.class.getDeclaredMethod(
			"extractListItems", GuiGraphicsExtractor.class, int.class, int.class, float.class);
		assertTrue(listItems.getDeclaringClass() == TransferableSelectionList.class,
			"extractListItems 应由 Mixin 合并进资源包列表类");

		Method dragged = TransferableSelectionList.class.getDeclaredMethod(
			"mouseDragged", MouseButtonEvent.class, double.class, double.class);
		assertTrue(dragged.getDeclaringClass() == TransferableSelectionList.class,
			"mouseDragged 应由 Mixin 合并进资源包列表类");

		// 起拖锚点与松手提交都依赖这两个软覆盖：未合并时拖动会静默失效。
		Method clicked = TransferableSelectionList.class.getDeclaredMethod(
			"mouseClicked", MouseButtonEvent.class, boolean.class);
		assertTrue(clicked.getDeclaringClass() == TransferableSelectionList.class,
			"mouseClicked 应由 Mixin 合并（用于记录按下点，不改原版点击结果）");
		Method released = TransferableSelectionList.class.getDeclaredMethod(
			"mouseReleased", MouseButtonEvent.class);
		assertTrue(released.getDeclaringClass() == TransferableSelectionList.class,
			"mouseReleased 应由 Mixin 合并（拖动结束提交并复位原版状态）");

		assertNotNull(TransferableSelectionList.class.getDeclaredField("tweakify$draggedEntry"),
			"拖动状态字段缺失：Mixin 未生效");
		assertNotNull(TransferableSelectionList.class.getDeclaredField("tweakify$pressEntry"),
			"按下点状态字段缺失：起拖锚点未生效");
	}

	@Test
	void modelEntryImplementsMoveTarget() throws Exception {
		assertTrue(MovablePackEntry.class.isAssignableFrom(PackSelectionModel.EntryBase.class),
			"资源包模型条目应实现拖动移动接口");
		assertTrue(TransferableSelectionListPackEntryAccessor.class.isAssignableFrom(
				TransferableSelectionList.PackEntry.class),
			"资源包列表条目应提供读取模型对象的访问器");
		// 搜索过滤时的落点换算依赖该实现：模型下标必须能直接从条目读回。
		Method modelIndex = PackSelectionModel.EntryBase.class.getDeclaredMethod("tweakify$modelIndex");
		assertEquals(int.class, modelIndex.getReturnType(),
			"tweakify$modelIndex 应返回模型下标（int）");
	}
}
