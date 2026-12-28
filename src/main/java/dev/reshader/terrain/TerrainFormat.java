package dev.reshader.terrain;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import org.lwjgl.system.MemoryUtil;

/**
 * The vertex format chunk meshes are built with while a shader pack is active: the game's block
 * format followed by the attributes packs expect (normal, tangent, sprite centre, block id and
 * the offset to the block centre). The leading part is identical to the game's own format, so
 * its shaders work on these meshes unchanged.
 */
public final class TerrainFormat {
	public static final String ENTITY = "rs_Entity";
	public static final String MID_TEX_COORD = "rs_MidTexCoord";
	public static final String TANGENT = "rs_Tangent";
	public static final String MID_BLOCK = "rs_MidBlock";

	public static final VertexFormat EXTENDED = VertexFormat.builder(0)
		.addAttribute("Position", GpuFormat.RGB32_FLOAT)
		.addAttribute("Color", GpuFormat.RGBA8_UNORM)
		.addAttribute("UV0", GpuFormat.RG32_FLOAT)
		.addAttribute("UV2", GpuFormat.RG16_SINT)
		.addAttribute("Normal", GpuFormat.RGBA8_SNORM)
		.addAttribute(MID_TEX_COORD, GpuFormat.RG32_FLOAT)
		.addAttribute(TANGENT, GpuFormat.RGBA8_SNORM)
		.addAttribute(ENTITY, GpuFormat.RG16_SINT)
		.addAttribute(MID_BLOCK, GpuFormat.RGBA8_SNORM)
		.build();

	private static final int STRIDE = EXTENDED.getVertexSize();
	private static final int UV = EXTENDED.getElement("UV0").offset();
	private static final int SKY_LIGHT = EXTENDED.getElement("UV2").offset() + 2;
	private static final int NORMAL = EXTENDED.getElement("Normal").offset();
	private static final int MID_TEX = EXTENDED.getElement(MID_TEX_COORD).offset();
	private static final int TANGENT_OFFSET = EXTENDED.getElement(TANGENT).offset();
	private static final int ENTITY_OFFSET = EXTENDED.getElement(ENTITY).offset();
	private static final int MID_BLOCK_OFFSET = EXTENDED.getElement(MID_BLOCK).offset();

	/** Whether chunk meshes are currently built in the extended format. */
	private static volatile boolean active;
	private static volatile boolean wanted;
	/** Whether what the pack in use has told the meshes, such as its block ids, has changed since they were built. */
	private static volatile boolean outdated;

	private TerrainFormat() {
	}

	public static boolean isActive() {
		return active;
	}

	/** Requests a format; it takes effect at the next safe point, where all chunk meshes are dropped. */
	public static void request(boolean extended) {
		wanted = extended;
	}

	/** Requests that all chunk meshes are built again, since they hold what another pack said about blocks. */
	public static void requestRebuild() {
		outdated = true;
	}

	/**
	 * Applies a pending request. Returns true when the format changed or the meshes are out of date, in
	 * which case the caller has to discard every chunk mesh and the buffers they live in.
	 */
	public static boolean applyRequest() {
		boolean rebuild = outdated && active;
		outdated = false;
		if (wanted == active) return rebuild;
		active = wanted;
		return true;
	}

	/** The format to use where the game would use its block format for chunk meshes. */
	public static VertexFormat select(VertexFormat original) {
		return active && original == DefaultVertexFormat.BLOCK ? EXTENDED : original;
	}

	private static byte snorm(float v) {
		return (byte) Math.round(Math.max(-1.0f, Math.min(1.0f, v)) * 127.0f);
	}

	private static byte offset(float blocks) {
		return (byte) Math.round(Math.max(-127.0f, Math.min(127.0f, blocks * 64.0f)));
	}

	/** Packs the unit normal of a quad, given its two diagonals, into the low three bytes of an RGBA8_SNORM attribute. */
	public static int packNormal(float ax, float ay, float az, float bx, float by, float bz) {
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (length > 1.0e-8f) {
			nx /= length;
			ny /= length;
			nz /= length;
		} else {
			nx = 0.0f;
			ny = 1.0f;
			nz = 0.0f;
		}
		return (snorm(nx) & 0xFF) | (snorm(ny) & 0xFF) << 8 | (snorm(nz) & 0xFF) << 16;
	}

	/**
	 * Packs a quad's tangent: the direction of increasing u, with the handedness of the texture
	 * mapping in w.
	 *
	 * @param normal the packed normal of the quad
	 * @param e1x    first edge of the quad (vertex 1 minus vertex 0), followed by the second (vertex 2 minus vertex 0)
	 * @param du1    change of the texture coordinates along the first edge, followed by the second
	 */
	public static int packTangent(
		int normal, float e1x, float e1y, float e1z, float e2x, float e2y, float e2z, float du1, float dv1, float du2, float dv2
	) {
		float nx = (byte) normal / 127.0f;
		float ny = (byte) (normal >> 8) / 127.0f;
		float nz = (byte) (normal >> 16) / 127.0f;

		float det = du1 * dv2 - du2 * dv1;
		float f = det == 0.0f ? 1.0f : 1.0f / det;
		float tx = f * (dv2 * e1x - dv1 * e2x);
		float ty = f * (dv2 * e1y - dv1 * e2y);
		float tz = f * (dv2 * e1z - dv1 * e2z);
		float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
		if (tl > 1.0e-8f) {
			tx /= tl;
			ty /= tl;
			tz /= tl;
		} else {
			tx = 1.0f;
			ty = 0.0f;
			tz = 0.0f;
		}
		float bx = f * (-du2 * e1x + du1 * e2x);
		float by = f * (-du2 * e1y + du1 * e2y);
		float bz = f * (-du2 * e1z + du1 * e2z);
		// cross(normal, tangent) . bitangent
		float handedness = (ny * tz - nz * ty) * bx + (nz * tx - nx * tz) * by + (nx * ty - ny * tx) * bz;
		return (snorm(tx) & 0xFF) | (snorm(ty) & 0xFF) << 8 | (snorm(tz) & 0xFF) << 16 | ((handedness < 0.0f ? -127 : 127) & 0xFF) << 24;
	}

	/** Packs the block id and render type a vertex belongs to (the mc_Entity attribute). */
	public static int packEntity(TerrainContext context) {
		return (context.blockId & 0xFFFF) | (context.renderType & 0xFFFF) << 16;
	}

	/** Packs the offset from a vertex to the centre of its block, and the block's light emission (the at_midBlock attribute). */
	public static int packMidBlock(TerrainContext context, float x, float y, float z) {
		return (offset(context.centerX - x) & 0xFF)
			| (offset(context.centerY - y) & 0xFF) << 8
			| (offset(context.centerZ - z) & 0xFF) << 16
			| (context.emission & 0xFF) << 24;
	}

	/**
	 * Fills the extended attributes of a finished quad.
	 *
	 * @param quad          address of the first of the quad's four vertices
	 * @param computeNormal whether the mesher left the normal unset
	 */
	public static void finishQuad(long quad, TerrainContext context, boolean computeNormal) {
		long v0 = quad;
		long v1 = quad + STRIDE;
		long v2 = quad + 2L * STRIDE;
		long v3 = quad + 3L * STRIDE;

		float x0 = MemoryUtil.memGetFloat(v0);
		float y0 = MemoryUtil.memGetFloat(v0 + 4);
		float z0 = MemoryUtil.memGetFloat(v0 + 8);
		float x1 = MemoryUtil.memGetFloat(v1);
		float y1 = MemoryUtil.memGetFloat(v1 + 4);
		float z1 = MemoryUtil.memGetFloat(v1 + 8);
		float x2 = MemoryUtil.memGetFloat(v2);
		float y2 = MemoryUtil.memGetFloat(v2 + 4);
		float z2 = MemoryUtil.memGetFloat(v2 + 8);
		float x3 = MemoryUtil.memGetFloat(v3);
		float y3 = MemoryUtil.memGetFloat(v3 + 4);
		float z3 = MemoryUtil.memGetFloat(v3 + 8);

		float u0 = MemoryUtil.memGetFloat(v0 + UV);
		float w0 = MemoryUtil.memGetFloat(v0 + UV + 4);
		float u1 = MemoryUtil.memGetFloat(v1 + UV);
		float w1 = MemoryUtil.memGetFloat(v1 + UV + 4);
		float u2 = MemoryUtil.memGetFloat(v2 + UV);
		float w2 = MemoryUtil.memGetFloat(v2 + UV + 4);
		float u3 = MemoryUtil.memGetFloat(v3 + UV);
		float w3 = MemoryUtil.memGetFloat(v3 + UV + 4);

		// Normal: from the mesher, or from the quad's diagonals.
		int normal;
		if (computeNormal) {
			normal = packNormal(x2 - x0, y2 - y0, z2 - z0, x3 - x1, y3 - y1, z3 - z1);
			MemoryUtil.memPutInt(v0 + NORMAL, normal);
			MemoryUtil.memPutInt(v1 + NORMAL, normal);
			MemoryUtil.memPutInt(v2 + NORMAL, normal);
			MemoryUtil.memPutInt(v3 + NORMAL, normal);
		} else {
			normal = MemoryUtil.memGetInt(v0 + NORMAL);
		}

		int tangent = packTangent(normal, x1 - x0, y1 - y0, z1 - z0, x2 - x0, y2 - y0, z2 - z0, u1 - u0, w1 - w0, u2 - u0, w2 - w0);
		float midU = (u0 + u1 + u2 + u3) * 0.25f;
		float midV = (w0 + w1 + w2 + w3) * 0.25f;
		int entity = packEntity(context);

		for (int i = 0; i < 4; i++) {
			long v = quad + (long) i * STRIDE;
			MemoryUtil.memPutFloat(v + MID_TEX, midU);
			MemoryUtil.memPutFloat(v + MID_TEX + 4, midV);
			MemoryUtil.memPutInt(v + TANGENT_OFFSET, tangent);
			MemoryUtil.memPutInt(v + ENTITY_OFFSET, entity);
			if (MemoryUtil.memGetShort(v + SKY_LIGHT) > 0) context.seesSky = true;
			MemoryUtil.memPutInt(v + MID_BLOCK_OFFSET, packMidBlock(context, MemoryUtil.memGetFloat(v), MemoryUtil.memGetFloat(v + 4), MemoryUtil.memGetFloat(v + 8)));
		}
	}
}
