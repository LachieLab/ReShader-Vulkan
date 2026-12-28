package dev.reshader.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EndFlashTest {
	@Test
	void theFlashStandsWhereTheGameDrawsIt() {
		// By the game's turns, a pitch of nothing is the horizon, and -90 straight up.
		near(new Vector3f(0.0f, 0.0f, 100.0f), FrameUniforms.endFlashPosition(new Matrix4f(), 0.0f, 0.0f));
		near(new Vector3f(0.0f, 100.0f, 0.0f), FrameUniforms.endFlashPosition(new Matrix4f(), -90.0f, 40.0f));
		near(new Vector3f(-100.0f, 0.0f, 0.0f), FrameUniforms.endFlashPosition(new Matrix4f(), 0.0f, 90.0f));
	}

	@Test
	void theViewTurnsItAndItNeverHasNoLength() {
		Vector3f seen = FrameUniforms.endFlashPosition(new Matrix4f().rotateY((float) Math.toRadians(180.0)), 0.0f, 0.0f);
		near(new Vector3f(0.0f, 0.0f, -100.0f), seen);
		assertEquals(100.0f, FrameUniforms.endFlashPosition(new Matrix4f(), -37.0f, 211.0f).length(), 1.0e-3f);
	}

	private static void near(Vector3f expected, Vector3f actual) {
		assertEquals(0.0f, expected.distance(actual), 1.0e-3f, () -> expected + " but was " + actual);
	}
}
