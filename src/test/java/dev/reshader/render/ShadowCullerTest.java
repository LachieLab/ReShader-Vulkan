package dev.reshader.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadowCullerTest {
	/** A shadow map 128 blocks to each side, seen from straight above. */
	private static Matrix4f shadowFromAbove() {
		Matrix4f projection = new Matrix4f().ortho(-128.0f, 128.0f, -128.0f, 128.0f, 0.05f, 256.0f);
		Matrix4f view = new Matrix4f().translate(0.0f, 0.0f, -100.0f).rotateX((float) Math.toRadians(90.0));
		return projection.mul(view);
	}

	private static Matrix4f camera(float yawDegrees, float pitchDegrees) {
		return new Matrix4f()
			.perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f)
			.rotateX((float) Math.toRadians(pitchDegrees))
			.rotateY((float) Math.toRadians(yawDegrees));
	}

	private static boolean point(ShadowCuller culler, float x, float y, float z) {
		return culler.test(x - 0.01f, y - 0.01f, z - 0.01f, x + 0.01f, y + 0.01f, z + 0.01f);
	}

	/** Whether anything on the way from the point away from the light is on screen. */
	private static boolean shadowReachesView(Matrix4f viewProjection, Vector3f light, float x, float y, float z) {
		Vector4f clip = new Vector4f();
		for (float t = 0.0f; t < 600.0f; t += 0.2f) {
			viewProjection.transform(clip.set(x - light.x * t, y - light.y * t, z - light.z * t, 1.0f));
			if (clip.w > 0.0f && Math.abs(clip.x) <= clip.w && Math.abs(clip.y) <= clip.w) return true;
		}
		return false;
	}

	@Test
	void shadowVolumeAndDistance() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		assertEquals(ShadowCuller.INSIDE, culler.intersect(-8.0f, -8.0f, -8.0f, 8.0f, 8.0f, 8.0f));
		assertEquals(ShadowCuller.PARTIAL, culler.intersect(120.0f, 0.0f, 0.0f, 136.0f, 16.0f, 16.0f));
		assertEquals(ShadowCuller.OUTSIDE, culler.intersect(130.0f, 0.0f, 0.0f, 146.0f, 16.0f, 16.0f));
		// The light's view starts 100 blocks up and reaches 256 down.
		assertEquals(ShadowCuller.OUTSIDE, culler.intersect(0.0f, 101.0f, 0.0f, 16.0f, 117.0f, 16.0f));
		assertEquals(ShadowCuller.OUTSIDE, culler.intersect(0.0f, -180.0f, 0.0f, 16.0f, -164.0f, 16.0f));
		assertFalse(culler.limitedToView());

		culler.reset(shadowFromAbove(), 64.0);
		assertEquals(ShadowCuller.INSIDE, culler.intersect(-8.0f, -8.0f, -8.0f, 8.0f, 8.0f, 8.0f));
		assertEquals(ShadowCuller.PARTIAL, culler.intersect(56.0f, 0.0f, 0.0f, 72.0f, 16.0f, 16.0f));
		assertEquals(ShadowCuller.OUTSIDE, culler.intersect(65.0f, 0.0f, 0.0f, 81.0f, 16.0f, 16.0f));
	}

	@Test
	void leavesOutWhatIsBehindTheCamera() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		// Looking along negative z with the light overhead.
		assertTrue(culler.limitToView(camera(0.0f, 0.0f), 0.0f, 1.0f, 0.0f));
		assertTrue(culler.limitedToView());

		assertTrue(point(culler, 0.0f, 0.0f, -30.0f));
		assertTrue(point(culler, 0.0f, 60.0f, -30.0f), "a caster above the view shades what is in it");
		assertFalse(point(culler, 0.0f, 0.0f, 30.0f), "behind the camera");
		assertFalse(point(culler, 0.0f, 60.0f, 30.0f), "behind and above the camera");
		assertFalse(point(culler, 0.0f, -60.0f, -30.0f), "below the view: its shadow falls further down");
		assertFalse(point(culler, 100.0f, 0.0f, -10.0f), "far to the side");
		assertEquals(ShadowCuller.OUTSIDE, culler.intersect(-8.0f, -8.0f, 16.0f, 8.0f, 8.0f, 32.0f));

		// The player's own box stands around the camera.
		assertTrue(culler.test(-0.3f, -1.6f, -0.3f, 0.3f, 0.2f, 0.3f));
	}

	@Test
	void lightBehindTheCameraKeepsEverything() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		// Looking along negative z; the light shines from behind, down the view.
		assertTrue(culler.limitToView(camera(0.0f, 0.0f), 0.0f, 0.0f, 1.0f));
		assertFalse(culler.limitedToView());
		assertTrue(point(culler, 0.0f, 0.0f, 30.0f));
		assertTrue(point(culler, 80.0f, 10.0f, 50.0f));
	}

	@Test
	void lightAheadKeepsOnlyTheView() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		// Looking straight at the light: only what is on screen can shade what is on screen.
		assertTrue(culler.limitToView(camera(0.0f, 0.0f), 0.0f, 0.0f, -1.0f));
		assertTrue(point(culler, 0.0f, 0.0f, -30.0f));
		assertFalse(point(culler, 0.0f, 0.0f, 30.0f));
		assertFalse(point(culler, 60.0f, 0.0f, -20.0f));
		assertFalse(point(culler, 0.0f, 40.0f, -20.0f));
	}

	@Test
	void orthographicViewIsNotUsed() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		Matrix4f view = new Matrix4f().ortho(-10.0f, 10.0f, -10.0f, 10.0f, 0.05f, 100.0f);
		assertFalse(culler.limitToView(view, 0.0f, 1.0f, 0.0f));
		assertFalse(culler.limitedToView());
		assertTrue(point(culler, 0.0f, 0.0f, 30.0f));
	}

	@Test
	void safeZoneIsAlwaysDrawn() {
		ShadowCuller culler = new ShadowCuller();
		culler.reset(shadowFromAbove(), Double.MAX_VALUE);
		assertTrue(culler.limitToView(camera(0.0f, 0.0f), 0.0f, 1.0f, 0.0f));
		assertFalse(point(culler, 0.0f, 0.0f, 30.0f));
		culler.setSafeZone(48.0f);
		assertTrue(point(culler, 0.0f, 0.0f, 30.0f));
		assertEquals(ShadowCuller.INSIDE, culler.intersect(16.0f, 0.0f, 16.0f, 32.0f, 16.0f, 32.0f));
		assertEquals(ShadowCuller.PARTIAL, culler.intersect(40.0f, 0.0f, 40.0f, 56.0f, 16.0f, 56.0f));
		assertFalse(point(culler, 0.0f, 0.0f, 60.0f));
	}

	@Test
	void neverLeavesOutACasterThatMatters() {
		Random random = new Random(26_3);
		ShadowCuller culler = new ShadowCuller();
		// A shadow volume far larger than the points tried: only the view decides.
		Matrix4f everything = new Matrix4f().ortho(-4096.0f, 4096.0f, -4096.0f, 4096.0f, -4096.0f, 4096.0f);
		int kept = 0;
		int needed = 0;
		int total = 0;

		for (int scene = 0; scene < 200; scene++) {
			Matrix4f viewProjection = new Matrix4f()
				.perspective((float) Math.toRadians(30.0 + random.nextFloat() * 80.0), 0.8f + random.nextFloat() * 1.6f, 0.05f, 1024.0f)
				// The game's view bobbing sits between the projection and the camera's rotation.
				.translate((random.nextFloat() - 0.5f) * 0.2f, (random.nextFloat() - 0.5f) * 0.2f, 0.0f)
				.rotateZ((random.nextFloat() - 0.5f) * 0.1f)
				.rotateX((float) Math.toRadians(random.nextFloat() * 180.0 - 90.0))
				.rotateY((float) Math.toRadians(random.nextFloat() * 360.0));
			Vector3f light = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() * 0.5f, random.nextFloat() - 0.5f).normalize();

			culler.reset(everything, Double.MAX_VALUE);
			assertTrue(culler.limitToView(viewProjection, light.x, light.y, light.z));

			for (int i = 0; i < 200; i++) {
				float x = (random.nextFloat() - 0.5f) * 256.0f;
				float y = (random.nextFloat() - 0.5f) * 256.0f;
				float z = (random.nextFloat() - 0.5f) * 256.0f;
				boolean drawn = point(culler, x, y, z);
				boolean matters = shadowReachesView(viewProjection, light, x, y, z);
				if (matters) assertTrue(drawn, "scene " + scene + ": a caster at " + x + ", " + y + ", " + z + " was left out");
				total++;
				if (drawn) kept++;
				if (matters) needed++;
			}
		}

		// It has to pay off as well: little more is drawn than what matters.
		assertTrue(kept < total * 0.7, kept + " of " + total + " kept");
		assertTrue(kept < needed * 1.25 + total * 0.02, kept + " kept where " + needed + " matter");
	}
}
