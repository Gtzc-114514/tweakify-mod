package com.gtzc.tweakify.client.state;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 右键收割规则：成熟判定、饥饿消耗、锄头要求与各等级锄头的范围形状。
 */
class RightClickHarvestRulesTest {

	@Test
	void maturityIsInclusive() {
		assertFalse(RightClickHarvestRules.isMatureAge(6, 7));
		assertTrue(RightClickHarvestRules.isMatureAge(7, 7));
		assertTrue(RightClickHarvestRules.isMatureAge(8, 7));
	}

	@Test
	void hungerExhaustionFollowsLevel() {
		assertEquals(0.0F, RightClickHarvestRules.harvestExhaustion("none"), 1.0E-6F);
		assertEquals(0.004F, RightClickHarvestRules.harvestExhaustion("low"), 1.0E-6F);
		assertEquals(0.008F, RightClickHarvestRules.harvestExhaustion("normal"), 1.0E-6F);
		assertEquals(0.016F, RightClickHarvestRules.harvestExhaustion("high"), 1.0E-6F);
		assertEquals(0.0F, RightClickHarvestRules.harvestExhaustion("unknown"), 1.0E-6F);
	}

	@Test
	void cocoaBeansNeverRequireHoe() {
		assertFalse(RightClickHarvestRules.requiresHoe(true, true));
		assertTrue(RightClickHarvestRules.requiresHoe(true, false));
		assertFalse(RightClickHarvestRules.requiresHoe(false, false));
	}

	@Test
	void radiusOffsetsMatchTierShape() {
		assertEquals(0, RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.NONE).size());
		assertEquals(4, RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.CROSS).size());
		assertEquals(8, RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.SQUARE).size());
		assertEquals(12, RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.DIAMOND).size());
	}

	@Test
	void crossOnlyContainsOrthogonalNeighbours() {
		for (BlockPos offset : RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.CROSS)) {
			assertEquals(0, offset.getY(), "范围收割只在同一平面生效");
			assertEquals(1, Math.abs(offset.getX()) + Math.abs(offset.getZ()),
				"十字范围只包含四邻格: " + offset);
		}
	}

	@Test
	void diamondStaysWithinManhattanRadius() {
		List<BlockPos> offsets = RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.DIAMOND);
		for (BlockPos offset : offsets) {
			assertTrue(Math.abs(offset.getX()) + Math.abs(offset.getZ()) <= 2, "菱形范围越界: " + offset);
		}
		assertTrue(offsets.contains(new BlockPos(2, 0, 0)));
		assertTrue(offsets.contains(new BlockPos(1, 0, 1)));
		assertFalse(offsets.contains(new BlockPos(2, 0, 2)));
	}

	@Test
	void noneShapeHasNoTargets() {
		assertTrue(RightClickHarvestRules.radiusOffsets(RightClickHarvestRules.RadiusShape.NONE).isEmpty());
	}
}
