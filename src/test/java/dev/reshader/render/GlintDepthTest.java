package dev.reshader.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import org.junit.jupiter.api.Test;

class GlintDepthTest {
	/** The game's depth grows towards the camera: the glint goes where it is no farther away, and a little nearer for good measure. */
	@Test
	void glintIsDrawnWhereItIsNoFartherThanTheThing() {
		DepthStencilState glint = WorldPipeline.glintDepth(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true, 0.0f, 0.0f));
		assertEquals(CompareOp.GREATER_THAN_OR_EQUAL, glint.depthTest());
		assertFalse(glint.writeDepth());
		assertTrue(glint.depthBiasScaleFactor() > 0.0f);
		assertEquals(0.0f, glint.depthBiasConstant(), 0.0f);
	}

	@Test
	void aPipelineThatTestsTheOtherWayRoundIsFollowed() {
		DepthStencilState glint = WorldPipeline.glintDepth(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true, 1.0f, 3.0f));
		assertEquals(CompareOp.LESS_THAN_OR_EQUAL, glint.depthTest());
		assertFalse(glint.writeDepth());
		assertTrue(glint.depthBiasScaleFactor() < 1.0f);
		assertEquals(3.0f, glint.depthBiasConstant(), 0.0f);
	}
}
