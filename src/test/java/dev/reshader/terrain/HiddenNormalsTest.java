package dev.reshader.terrain;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The normal of a face, carried in its positions. */
class HiddenNormalsTest {
	private static final int STRIDE = 28;

	/** What the shader does with the bits. */
	private static Vector3f read(long vertex) {
		assertEquals(0b10110, MemoryUtil.memGetInt(vertex + 8) & 31);
		float x = ((MemoryUtil.memGetInt(vertex) & 63) - 32) / 31.0f;
		float y = ((MemoryUtil.memGetInt(vertex + 4) & 63) - 32) / 31.0f;
		Vector3f n = new Vector3f(x, y, 1.0f - Math.abs(x) - Math.abs(y));
		if (n.z < 0.0f) n.set((1.0f - Math.abs(y)) * (x < 0.0f ? -1.0f : 1.0f), (1.0f - Math.abs(x)) * (y < 0.0f ? -1.0f : 1.0f), n.z);
		return n.normalize();
	}

	/** A unit square looking along a normal, away from the origin. */
	private static void check(Vector3f normal, Vector3f corner, float tolerance) {
		Vector3f a = Math.abs(normal.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		Vector3f u = a.cross(normal, new Vector3f()).normalize();
		Vector3f v = normal.cross(u, new Vector3f());
		Vector3f[] corners = {new Vector3f(corner), new Vector3f(corner).add(u), new Vector3f(corner).add(u).add(v), new Vector3f(corner).add(v)};
		long quad = MemoryUtil.nmemCallocChecked(4, STRIDE);
		try {
			for (int i = 0; i < 4; i++) corners[i].getToAddress(quad + (long) i * STRIDE);
			HiddenNormals.hide(quad, 4, STRIDE);
			for (int i = 0; i < 4; i++) {
				long vertex = quad + (long) i * STRIDE;
				assertTrue(read(vertex).distance(normal) <= tolerance, normal + " read as " + read(vertex));
				assertTrue(new Vector3f().setFromAddress(vertex).distance(corners[i]) < 1.0e-4f);
			}
		} finally {
			MemoryUtil.nmemFree(quad);
		}
	}

	@Test
	void facesOfABlockAreExact() {
		for (int axis = 0; axis < 3; axis++) {
			for (int sign = -1; sign <= 1; sign += 2) {
				Vector3f normal = new Vector3f().setComponent(axis, sign);
				check(normal, new Vector3f(3.3f, -1.62f, 7.9f), 1.0e-4f);
				check(normal, new Vector3f(), 1.0e-4f);
			}
		}
	}

	@Test
	void aSwingingDoorIsCloseEnough() {
		for (int degrees = 0; degrees < 360; degrees += 7) {
			double angle = Math.toRadians(degrees);
			check(new Vector3f((float) Math.cos(angle), 0.0f, (float) Math.sin(angle)), new Vector3f(-2.4f, 0.1f, 1.7f), 0.06f);
			check(new Vector3f((float) Math.cos(angle), -0.8f, (float) Math.sin(angle)).normalize(), new Vector3f(-2.4f, 0.1f, 1.7f), 0.06f);
		}
	}
}
