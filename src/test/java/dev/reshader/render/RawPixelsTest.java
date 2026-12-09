package dev.reshader.render;

import dev.reshader.pack.TextureDirective;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RawPixelsTest {
	@Test
	void parsesTextureProperties() {
		TextureDirective image = TextureDirective.parse("/lib/noise.png");
		assertFalse(image.raw());
		assertEquals("lib/noise.png", image.path());

		TextureDirective volume = TextureDirective.parse("image/scattering.dat TEXTURE_3D RGB16F 32 64 32 RGB HALF_FLOAT");
		assertTrue(volume.raw());
		assertEquals(3, volume.dimensions());
		assertEquals(32, volume.width());
		assertEquals(64, volume.height());
		assertEquals(32, volume.depth());
		assertEquals("RGB16F", volume.internalFormat());
		assertEquals("HALF_FLOAT", volume.pixelType());

		TextureDirective flat = TextureDirective.parse("image/lut.bin TEXTURE_2D rgba8 256 16 RGBA UNSIGNED_BYTE");
		assertEquals(2, flat.dimensions());
		assertEquals(1, flat.depth());
		assertEquals("RGBA8", flat.internalFormat());

		assertNull(TextureDirective.parse("image/lut.bin TEXTURE_2D RGBA8 256 RGBA UNSIGNED_BYTE"));
		assertNull(TextureDirective.parse("image/lut.bin TEXTURE_CUBE RGBA8 256 256 RGBA UNSIGNED_BYTE"));
	}

	@Test
	void widensThreeChannelsToFour() {
		byte[] data = {10, 20, 30, (byte) 200, (byte) 210, (byte) 220};
		RawPixels.Image image = RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_2D RGB8 2 1 RGB UNSIGNED_BYTE"), data);
		assertEquals(RawPixels.Kind.UNORM8, image.kind());
		assertEquals(4, image.channels());
		byte[] out = new byte[8];
		image.pixels().get(0, out);
		assertEquals(10, out[0]);
		assertEquals(30, out[2]);
		assertEquals((byte) 255, out[3]);
		assertEquals((byte) 200, out[4]);
		assertEquals((byte) 255, out[7]);
	}

	@Test
	void convertsBetweenChannelTypes() {
		ByteBuffer data = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
		data.putFloat(0.5f).putFloat(2.0f);
		RawPixels.Image halves = RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_1D R16F 2 RED FLOAT"), data.array());
		assertEquals(RawPixels.Kind.FLOAT16, halves.kind());
		assertEquals(1, halves.channels());
		assertEquals(0.5f, Float.float16ToFloat(halves.pixels().getShort(0)));
		assertEquals(2.0f, Float.float16ToFloat(halves.pixels().getShort(2)));

		// swapped channel order, bytes to the same bytes
		RawPixels.Image swapped = RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_2D RGBA8 1 1 BGRA UNSIGNED_BYTE"), new byte[]{1, 2, 3, 4});
		assertEquals(3, swapped.pixels().get(0));
		assertEquals(1, swapped.pixels().get(2));
		assertEquals(4, swapped.pixels().get(3));

		RawPixels.Image wide = RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_2D R16 1 1 RED UNSIGNED_BYTE"), new byte[]{(byte) 255});
		assertEquals((short) 0xFFFF, wide.pixels().getShort(0));
	}

	@Test
	void rejectsWhatDoesNotFit() {
		assertThrows(IllegalArgumentException.class,
			() -> RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_2D RGBA8 4 4 RGBA UNSIGNED_BYTE"), new byte[12]));
		assertThrows(IllegalArgumentException.class,
			() -> RawPixels.decode(TextureDirective.parse("a.dat TEXTURE_2D R8UI 1 1 RED_INTEGER UNSIGNED_BYTE"), new byte[1]));
	}

	/** Reads the atlas the way the translated shaders do, and compares with filtering the volume itself. */
	@Test
	void atlasReadsLikeTheVolume() {
		int w = 5;
		int h = 4;
		int d = 7;
		byte[] data = new byte[w * h * d];
		new Random(3).nextBytes(data);
		TextureDirective directive = TextureDirective.parse("a.dat TEXTURE_3D R8 5 4 7 RED UNSIGNED_BYTE");
		RawPixels.Image volume = RawPixels.decode(directive, data);
		assertNotNull(volume);

		Random random = new Random(11);
		for (boolean clamp : new boolean[]{false, true}) {
			RawPixels.Image atlas = RawPixels.atlas(volume, w, h, d, clamp);
			int columns = RawPixels.columns(d);
			assertEquals(3, columns);
			assertEquals(columns * (w + 2), atlas.width());
			assertEquals(3 * (h + 2), atlas.height());

			for (int n = 0; n < 4000; n++) {
				float x = random.nextFloat() * 3.0f - 1.0f;
				float y = random.nextFloat() * 3.0f - 1.0f;
				float z = random.nextFloat() * 3.0f - 1.0f;
				if (n < 8) {
					// the corners, where every border matters
					x = (n & 1) == 0 ? 0.001f : 0.999f;
					y = (n & 2) == 0 ? 0.001f : 0.999f;
					z = (n & 4) == 0 ? 0.001f : 0.999f;
				}
				double expected = filterVolume(data, w, h, d, clamp, x, y, z);
				double actual = filterAtlas(atlas, w, h, d, columns, clamp, x, y, z);
				assertEquals(expected, actual, 1.0e-3, "at " + x + " " + y + " " + z + (clamp ? " clamped" : " repeated"));
			}
		}
	}

	private static int wrap(int i, int size, boolean clamp) {
		return clamp ? Math.clamp(i, 0, size - 1) : Math.floorMod(i, size);
	}

	/** Trilinear filtering as a graphics card does it. */
	private static double filterVolume(byte[] data, int w, int h, int d, boolean clamp, float x, float y, float z) {
		double fx = x * w - 0.5;
		double fy = y * h - 0.5;
		double fz = z * d - 0.5;
		if (clamp) {
			fx = Math.clamp(fx, 0.0, w - 1.0);
			fy = Math.clamp(fy, 0.0, h - 1.0);
			fz = Math.clamp(fz, 0.0, d - 1.0);
		}
		int x0 = (int) Math.floor(fx);
		int y0 = (int) Math.floor(fy);
		int z0 = (int) Math.floor(fz);
		double sum = 0.0;
		for (int k = 0; k < 8; k++) {
			int xi = wrap(x0 + (k & 1), w, clamp);
			int yi = wrap(y0 + (k >> 1 & 1), h, clamp);
			int zi = wrap(z0 + (k >> 2 & 1), d, clamp);
			double weight = ((k & 1) == 0 ? 1.0 - (fx - x0) : fx - x0) * ((k & 2) == 0 ? 1.0 - (fy - y0) : fy - y0) * ((k & 4) == 0 ? 1.0 - (fz - z0) : fz - z0);
			sum += weight * (data[(zi * h + yi) * w + xi] & 0xFF);
		}
		return sum / 255.0;
	}

	/** The same steps as rs_texture3D in the translated shaders. */
	private static double filterAtlas(RawPixels.Image atlas, int w, int h, int d, int columns, boolean clamp, float x, float y, float z) {
		double qx = (clamp ? Math.clamp(x, 0.0f, 1.0f) : x - Math.floor(x)) * w;
		double qy = (clamp ? Math.clamp(y, 0.0f, 1.0f) : y - Math.floor(y)) * h;
		double qz = (clamp ? Math.clamp(z, 0.0f, 1.0f) : z - Math.floor(z)) * d;
		double zf = Math.floor(qz - 0.5);
		int s0 = (int) zf;
		int s1 = s0 + 1;
		if (clamp) {
			s0 = Math.clamp(s0, 0, d - 1);
			s1 = Math.clamp(s1, 0, d - 1);
		} else {
			s0 = (s0 + d) % d;
			s1 = (s1 + d) % d;
		}
		double f = qz - 0.5 - zf;
		return bilinear(atlas, slice(s0, columns, w, h, 0) + qx, slice(s0, columns, w, h, 1) + qy) * (1.0 - f)
			+ bilinear(atlas, slice(s1, columns, w, h, 0) + qx, slice(s1, columns, w, h, 1) + qy) * f;
	}

	private static int slice(int slice, int columns, int w, int h, int axis) {
		return axis == 0 ? slice % columns * (w + 2) + 1 : slice / columns * (h + 2) + 1;
	}

	/** A filtered read of the atlas at a position in texels, clamped at its edges. */
	private static double bilinear(RawPixels.Image atlas, double x, double y) {
		double fx = x - 0.5;
		double fy = y - 0.5;
		int x0 = (int) Math.floor(fx);
		int y0 = (int) Math.floor(fy);
		double sum = 0.0;
		for (int k = 0; k < 4; k++) {
			int xi = Math.clamp(x0 + (k & 1), 0, atlas.width() - 1);
			int yi = Math.clamp(y0 + (k >> 1), 0, atlas.height() - 1);
			double weight = ((k & 1) == 0 ? 1.0 - (fx - x0) : fx - x0) * ((k & 2) == 0 ? 1.0 - (fy - y0) : fy - y0);
			sum += weight * (atlas.pixels().get(yi * atlas.width() + xi) & 0xFF);
		}
		return sum / 255.0;
	}
}
