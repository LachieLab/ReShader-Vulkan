package dev.reshader.terrain;

import org.lwjgl.system.MemoryUtil;

/**
 * Hands the direction a face looks in to the pack's shaders where the game's vertex format has no room
 * for it: blocks drawn outside chunk meshes, such as those a piston pushes, falling sand and what other
 * mods animate. The game's shaders need no normal there, a pack lights by it.
 *
 * <p>The normal goes into the lowest bits of the position's three floats. That moves a vertex by less than
 * a tenth of a millimetre within a dozen blocks of the camera, and leaves the format, the game's shaders and
 * the pipelines of other mods as they are.
 */
public final class HiddenNormals {
	private static final int UV_BITS = 6;
	private static final int MARK_BITS = 5;
	private static final int UV_MASK = (1 << UV_BITS) - 1;
	private static final int MARK_MASK = (1 << MARK_BITS) - 1;
	/** Tells positions with a normal in them from meshes that were built some other way. */
	private static final int MARK = 0b10110;
	/** Positions closer to zero than this are moved here, so that a changed low bit does not make a denormal. */
	private static final float SMALLEST = 0x1p-20f;

	/** GLSL: the normal in {@code Position}, or straight up when there is none. */
	public static final String GLSL = """
		vec3 rs_hiddenNormal(vec3 position) {
			uvec3 bits = floatBitsToUint(position);
			if ((bits.z & %du) != %du) return vec3(0.0, 1.0, 0.0);
			vec2 e = (vec2(bits.xy & %du) - %d.0) / %d.0;
			vec3 n = vec3(e, 1.0 - abs(e.x) - abs(e.y));
			if (n.z < 0.0) n.xy = (1.0 - abs(n.yx)) * vec2(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0);
			return normalize(n);
		}
		""".formatted(MARK_MASK, MARK, UV_MASK, 1 << (UV_BITS - 1), (1 << (UV_BITS - 1)) - 1);

	private HiddenNormals() {
	}

	/** Puts the normals of a mesh of quads into its positions, which come first in each vertex. */
	public static void hide(long vertices, int count, int stride) {
		for (int quad = 0; quad + 4 <= count; quad += 4) {
			long v0 = vertices + (long) quad * stride;
			long v1 = v0 + stride;
			long v2 = v1 + stride;
			long v3 = v2 + stride;

			float ax = MemoryUtil.memGetFloat(v2) - MemoryUtil.memGetFloat(v0);
			float ay = MemoryUtil.memGetFloat(v2 + 4) - MemoryUtil.memGetFloat(v0 + 4);
			float az = MemoryUtil.memGetFloat(v2 + 8) - MemoryUtil.memGetFloat(v0 + 8);
			float bx = MemoryUtil.memGetFloat(v3) - MemoryUtil.memGetFloat(v1);
			float by = MemoryUtil.memGetFloat(v3 + 4) - MemoryUtil.memGetFloat(v1 + 4);
			float bz = MemoryUtil.memGetFloat(v3 + 8) - MemoryUtil.memGetFloat(v1 + 8);
			float nx = ay * bz - az * by;
			float ny = az * bx - ax * bz;
			float nz = ax * by - ay * bx;

			// Octahedral: the sphere folded onto a square, on which the six directions of a block's faces are exact.
			float sum = Math.abs(nx) + Math.abs(ny) + Math.abs(nz);
			if (!(sum > 1.0e-12f)) {
				nx = 0.0f;
				ny = 1.0f;
				nz = 0.0f;
				sum = 1.0f;
			}
			float u = nx / sum;
			float v = ny / sum;
			if (nz < 0.0f) {
				float folded = (1.0f - Math.abs(v)) * (u < 0.0f ? -1.0f : 1.0f);
				v = (1.0f - Math.abs(u)) * (v < 0.0f ? -1.0f : 1.0f);
				u = folded;
			}

			for (int i = 0; i < 4; i++) {
				long vertex = v0 + (long) i * stride;
				put(vertex, UV_MASK, pack(u));
				put(vertex + 4, UV_MASK, pack(v));
				put(vertex + 8, MARK_MASK, MARK);
			}
		}
	}

	private static int pack(float v) {
		int half = 1 << (UV_BITS - 1);
		return Math.round(v * (half - 1)) + half;
	}

	private static void put(long address, int mask, int value) {
		float old = MemoryUtil.memGetFloat(address);
		if (Math.abs(old) < SMALLEST) old = SMALLEST;
		MemoryUtil.memPutInt(address, Float.floatToRawIntBits(old) & ~mask | value);
	}
}
