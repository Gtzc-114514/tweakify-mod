package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 背包菜单槽位号与背包下标的映射：创造模式逐槽清空与猪灵自动换装共用同一份换算。
 *
 * <p>InventoryMenu 布局：0 合成结果、1–4 合成格、5–8 盔甲、9–35 主背包、
 * 36–44 快捷栏、45 副手；收藏只覆盖背包下标 0–35。
 */
class ItemFavoriteMenuSlotMappingTest {
	@Test
	void mapsBackpackAndHotbarSlots() {
		assertEquals(9, ItemFavoriteService.inventoryIndexForMenuSlot(9));
		assertEquals(35, ItemFavoriteService.inventoryIndexForMenuSlot(35));
		// 快捷栏菜单槽位 36–44 对应背包下标 0–8。
		assertEquals(0, ItemFavoriteService.inventoryIndexForMenuSlot(36));
		assertEquals(8, ItemFavoriteService.inventoryIndexForMenuSlot(44));
	}

	@Test
	void rejectsSlotsOutsideTheFavoriteRange() {
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(-1));
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(0));
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(1));
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(5));
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(8));
		assertEquals(-1, ItemFavoriteService.inventoryIndexForMenuSlot(45));
	}
}
