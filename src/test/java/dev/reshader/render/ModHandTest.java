package dev.reshader.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import org.junit.jupiter.api.Test;

class ModHandTest {
	/** What another mod draws in the hand with its own shaders goes to the pack's hand program when it has what a held thing has. */
	@Test
	void texturedColouredCornersAreAHeldThing() {
		assertTrue(ProgramMapping.drawsLikeAHeldThing(DefaultVertexFormat.ENTITY));
		assertTrue(ProgramMapping.drawsLikeAHeldThing(DefaultVertexFormat.BLOCK));
	}

	@Test
	void whatHasNoTextureOrNoColourKeepsItsOwnShaders() {
		assertFalse(ProgramMapping.drawsLikeAHeldThing(DefaultVertexFormat.POSITION));
		assertFalse(ProgramMapping.drawsLikeAHeldThing(DefaultVertexFormat.POSITION_COLOR));
		assertFalse(ProgramMapping.drawsLikeAHeldThing(DefaultVertexFormat.POSITION_TEX));
	}
}
