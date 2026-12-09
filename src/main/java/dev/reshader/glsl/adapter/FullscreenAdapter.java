package dev.reshader.glsl.adapter;

import dev.reshader.glsl.VertexAdapter;

import java.util.Set;

/**
 * Adapter for full-screen passes (deferred, composite, final, ...). Geometry is a single
 * oversized triangle generated from the vertex index, so no vertex buffer is needed.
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

	private FullscreenAdapter() {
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
			""";
	}

	@Override
	public String vertexInit(Set<String> used) {
		return """
				vec2 rs_uv = vec2(float((gl_VertexIndex << 1) & 2), float(gl_VertexIndex & 2));
				rs_Vertex = vec4(rs_uv, 0.0, 1.0);
				rs_MultiTexCoord0 = vec4(rs_uv, 0.0, 1.0);
			""";
	}

	@Override
	public String vertexPost(Set<String> used) {
		return "";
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
