package com.gtzc.tweakify.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * 虚影物品配色：只对登记过的屏幕坐标生效，换帧后自动清空。
 */
class GhostItemTintTest {
	@Test
	void tintsOnlyMarkedPositions() {
		GhostItemTint.beginFrame();
		GhostItemTint.mark(10, 20);
		int tinted = GhostItemTint.tint(10, 20, -1);
		assertNotEquals(-1, tinted, "marked position must be tinted");
		assertEquals(tinted, GhostItemTint.tint(10, 20, -1), "tint must be stable");
		assertEquals(-1, GhostItemTint.tint(11, 20, -1), "unmarked position keeps the original color");
		assertEquals(-1, GhostItemTint.tint(10, 21, -1), "unmarked position keeps the original color");
	}

	@Test
	void frameResetDropsMarks() {
		GhostItemTint.beginFrame();
		GhostItemTint.mark(-5, 300);
		assertNotEquals(-1, GhostItemTint.tint(-5, 300, -1));
		GhostItemTint.beginFrame();
		assertEquals(-1, GhostItemTint.tint(-5, 300, -1), "marks must not leak into the next frame");
	}
}
