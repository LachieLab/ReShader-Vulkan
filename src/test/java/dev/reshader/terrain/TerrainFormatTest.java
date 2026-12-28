package dev.reshader.terrain;

import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a finished quad tells about the light in its section. */
class TerrainFormatTest {
	private static boolean seesSky(int blockLight, int skyLightOfOneCorner) {
		int stride = TerrainFormat.EXTENDED.getVertexSize();
		int light = TerrainFormat.EXTENDED.getElement("UV2").offset();
		long quad = MemoryUtil.nmemCallocChecked(4, stride);
		try {
			for (int i = 0; i < 4; i++) {
				MemoryUtil.memPutFloat(quad + (long) i * stride, i == 1 || i == 2 ? 1.0f : 0.0f);
				MemoryUtil.memPutFloat(quad + (long) i * stride + 8, i >= 2 ? 1.0f : 0.0f);
				MemoryUtil.memPutShort(quad + (long) i * stride + light, (short) blockLight);
			}
			MemoryUtil.memPutShort(quad + 3L * stride + light + 2, (short) skyLightOfOneCorner);
			TerrainContext context = new TerrainContext();
			TerrainFormat.finishQuad(quad, context, true);
			return context.seesSky;
		} finally {
			MemoryUtil.nmemFree(quad);
		}
	}

	@Test
	void skyLightOnOneCornerIsEnough() {
		assertEquals(true, seesSky(0, 16));
		assertEquals(true, seesSky(240, 240));
	}

	@Test
	void lampsAreNotTheSky() {
		assertEquals(false, seesSky(0, 0));
		assertEquals(false, seesSky(240, 0));
	}

	@Test
	void meshesAreBuiltAgainOnceForAnotherPack() {
		TerrainFormat.request(true);
		assertEquals(true, TerrainFormat.applyRequest());
		assertEquals(false, TerrainFormat.applyRequest());
		TerrainFormat.requestRebuild();
		assertEquals(true, TerrainFormat.applyRequest());
		assertEquals(false, TerrainFormat.applyRequest());
		TerrainFormat.request(false);
		assertEquals(true, TerrainFormat.applyRequest());
		TerrainFormat.requestRebuild();
		assertEquals(false, TerrainFormat.applyRequest());
	}
}
