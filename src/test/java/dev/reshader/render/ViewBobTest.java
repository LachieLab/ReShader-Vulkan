package dev.reshader.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

class ViewBobTest {
	private static Matrix4f projection() {
		// As the game makes it: a near plane of 5 cm and a far one many chunks out.
		return new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f);
	}

	@Test
	void nothingAddedIsNoBob() {
		Matrix4f out = new Matrix4f().scale(3.0f);
		assertFalse(FrameUniforms.viewBob(projection(), projection(), out));
		assertTrue(out.equals(new Matrix4f(), 0.0f));
	}

	@Test
	void walkingSwayIsTakenOutOfTheProjection() {
		// The game's own order: sideways and down, then a roll and a nod.
		Matrix4f bob = new Matrix4f().translate(0.04f, -0.07f, 0.0f).rotateZ((float) Math.toRadians(0.25)).rotateX((float) Math.toRadians(0.4));
		Matrix4f drawn = projection().mul(bob);
		Matrix4f out = new Matrix4f();
		assertTrue(FrameUniforms.viewBob(projection(), drawn, out));
		assertTrue(out.equals(bob, 1.0e-6f), () -> "expected\n" + bob + "got\n" + out);
		// Put back together, the two are the matrix the game draws with.
		assertTrue(projection().mul(out).equals(drawn, 1.0e-5f));
		assertEquals(1.0f, out.m33(), 0.0f);
	}

	@Test
	void aProjectionChangedSomeOtherWayIsLeftAlone() {
		// Not something a move of the camera can explain: another field of view.
		Matrix4f other = new Matrix4f().perspective((float) Math.toRadians(30.0), 16.0f / 9.0f, 0.05f, 1024.0f).translate(0.0f, 0.0f, 0.5f);
		other.m23(-0.7f);
		Matrix4f out = new Matrix4f();
		assertFalse(FrameUniforms.viewBob(projection(), other, out));
		assertTrue(out.equals(new Matrix4f(), 0.0f));
	}
}
