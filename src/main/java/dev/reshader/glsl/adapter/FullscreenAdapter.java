package dev.reshader.glsl.adapter;

import dev.reshader.glsl.VertexAdapter;

import java.util.Set;

/**
 * Adapter for full-screen passes (deferred, composite, final, ...). Geometry is a quad of two
 * triangles generated from the vertex index, so no vertex buffer is needed. It is a quad and not
 * one oversized triangle because packs move and shrink it to draw to a part of a buffer, and what
 * they draw then has to end where the quad they expect ends.
 */
public final class FullscreenAdapter implements VertexAdapter {
	public static final FullscreenAdapter INSTANCE = new FullscreenAdapter();

	private static final String MATRICES = """
		const mat4 rs_ModelViewMatrix = mat4(1.0);
		const mat4 rs_ModelViewMatrixInverse = mat4(1.0);
		const mat4 rs_ProjectionMatrix = mat4(2.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, -1.0, -1.0, 0.0, 1.0);
		const mat4 rs_ProjectionMatrixInverse = mat4(0.5, 0.0, 0.0, 0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.5, 0.5, 0.0, 1.0);
		const mat4 rs_ModelViewProjectionMatrix = rs_ProjectionMatrix;
		const mat3 rs_NormalMatrix = mat3(1.0);
		const mat4 rs_TextureMatrix0 = mat4(1.0);
		const mat4 rs_TextureMatrix1 = mat4(1.0);
		const mat4 rs_TextureMatrix2 = mat4(1.0);
		const vec3 rs_ChunkOffset = vec3(0.0);
		const vec4 rs_EntityColor = vec4(0.0);
		const int rs_EntityId = 0;
		const int rs_BlockEntityId = 0;
		const int rs_ItemId = 0;
		const float rs_AlphaTestRef = 0.0;
		const int rs_RenderStage = 0;
		const int rs_InstanceId = 0;
		""";

	/** How many vertices a full-screen pass draws. */
	public static final int VERTICES = 6;

	/** The part of the target that is drawn to, as scale and offset in each direction, or null for all of it. */
	private final float[] region;

	private FullscreenAdapter() {
		this.region = null;
	}

	private FullscreenAdapter(float[] region) {
		this.region = region;
	}

	/** An adapter for a program that draws to a part of its targets only: its size and its lower left corner, as fractions. */
	public static FullscreenAdapter scaled(float scale, float offsetX, float offsetY) {
		return new FullscreenAdapter(new float[]{scale, offsetX, offsetY});
	}

	@Override
	public String albedoSampler() {
		return "rs_white";
	}

	@Override
	public String lightmapSampler() {
		return "rs_white";
	}

	@Override
	public String vertexDecls(Set<String> used) {
		return MATRICES + """
			vec4 rs_Vertex;
			vec4 rs_MultiTexCoord0;
			const vec4 rs_MultiTexCoord1 = vec4(0.0, 0.0, 0.0, 1.0);
			const vec4 rs_MultiTexCoord2 = vec4(0.0, 0.0, 0.0, 1.0);
			const vec4 rs_MultiTexCoord3 = vec4(0.0, 0.0, 0.0, 1.0);
			const vec4 rs_OverlayUV = vec4(0.0);
			const vec3 rs_Normal = vec3(0.0, 0.0, 1.0);
			const vec3 rs_vaNormal = vec3(0.0, 0.0, 1.0);
			const vec4 rs_Color = vec4(1.0);
			const vec4 rs_SecondaryColor = vec4(0.0);
			const float rs_FogCoord = 0.0;
			const vec4 rs_mc_Entity = vec4(0.0);
			const vec4 rs_mc_midTexCoord = vec4(0.0);
			const vec4 rs_at_tangent = vec4(1.0, 0.0, 0.0, 1.0);
			const vec4 rs_at_midBlock = vec4(0.0);
			const vec4 rs_at_velocity = vec4(0.0);
			const float rs_mc_chunkFade = -1.0;
			""";
	}

	@Override
	public String vertexInit(Set<String> used) {
		return """
				const vec2 rs_corners[6] = vec2[6](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
				vec2 rs_uv = rs_corners[gl_VertexIndex];
				rs_Vertex = vec4(rs_uv, 0.0, 1.0);
				rs_MultiTexCoord0 = vec4(rs_uv, 0.0, 1.0);
			""";
	}

	@Override
	public String vertexPost(Set<String> used) {
		if (this.region == null) return "";
		// There is no viewport to set, so the quad itself is moved; a scissor cuts off what sticks out.
		return "\tgl_Position.xy = (((gl_Position.xy / gl_Position.w * 0.5 + 0.5) * " + this.region[0] + " + vec2(" + this.region[1] + ", " + this.region[2]
			+ ")) * 2.0 - 1.0) * gl_Position.w;\n";
	}

	@Override
	public String fragmentDecls(Set<String> used) {
		return MATRICES;
	}

	@Override
	public String fragmentInit(Set<String> used) {
		return "";
	}
}
