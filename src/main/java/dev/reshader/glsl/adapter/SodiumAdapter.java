package dev.reshader.glsl.adapter;

import dev.reshader.glsl.VertexAdapter;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Adapter for terrain drawn by Sodium's chunk renderer. Sodium keeps its own compact vertex
 * layout (quantised positions and texture coordinates, light and section index packed into
 * bytes) and its own uniforms, so the inputs packs expect are unpacked here. When chunk meshes
 * are built with ReShader's extra attributes, those follow Sodium's own in each vertex.
 */
public final class SodiumAdapter implements VertexAdapter {
	/** Sodium's uniform block as of 0.9.2; later versions added the camera offset. */
	private static final String GLOBALS = "mat4 u_ProjectionMatrix; mat4 u_ModelViewMatrix; vec4 u_FogColor; %svec2 u_EnvironmentFog; "
		+ "vec2 u_RenderFog; vec2 u_TexelSize; vec2 u_TexCoordShrink; float u_FadePeriodInv; bool u_UseRGSS;";

	private final HostAdapter.Config c;
	private boolean entityColorVarying;

	private final String globalsBlock;

	public SodiumAdapter(HostAdapter.Config config) {
		this.c = config;
		String members = config.sodiumGlobals != null ? config.sodiumGlobals : GLOBALS.formatted(config.sodiumCameraOffset ? "vec3 u_CameraOffset; " : "");
		this.globalsBlock = "layout(std140) uniform u_Globals { " + members + " };\n";
	}

	private boolean has(String element) {
		return this.c.elements.contains(element);
	}

	@Override
	public String albedoSampler() {
		return this.c.albedoSampler;
	}

	@Override
	public String lightmapSampler() {
		return this.c.lightmapSampler;
	}

	private void appendConstants(StringBuilder sb) {
		sb.append("const float rs_AlphaTestRef = ").append(this.c.alphaTestRef).append(";\n");
		sb.append("const int rs_RenderStage = ").append(this.c.renderStage).append(";\n");
	}

	private void appendMatrixInit(StringBuilder sb, Set<String> used) {
		if (this.c.shadow) {
			sb.append("\trs_ModelViewMatrix = ${frame:rsShadowFromView} * u_ModelViewMatrix;\n");
			sb.append("\trs_ProjectionMatrix = ${frame:shadowProjection};\n");
		} else {
			sb.append("\trs_ModelViewMatrix = ${frame:rsViewBob} * u_ModelViewMatrix;\n");
			sb.append("\trs_ProjectionMatrix = RS_TO_GL_CLIP * (u_ProjectionMatrix * ${frame:rsViewBobInverse});\n");
		}
		sb.append("\trs_NormalMatrix = mat3(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ModelViewMatrixInverse")) sb.append("\trs_ModelViewMatrixInverse = inverse(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ProjectionMatrixInverse")) {
			sb.append(this.c.shadow ? "\trs_ProjectionMatrixInverse = ${frame:shadowProjectionInverse};\n" : "\trs_ProjectionMatrixInverse = inverse(rs_ProjectionMatrix);\n");
		}
		if (used.contains("rs_ModelViewProjectionMatrix")) sb.append("\trs_ModelViewProjectionMatrix = rs_ProjectionMatrix * rs_ModelViewMatrix;\n");
		sb.append("\trs_TextureMatrix0 = mat4(1.0);\n");
	}

	@Override
	public String vertexDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(2048);
		sb.append(this.globalsBlock);
		// Per region: its origin relative to the camera.
		sb.append("layout(push_constant) uniform PC { vec3 u_RegionOffset; int u_CurrentTime; uint u_RegionID; };\n");

		int loc = 0;
		sb.append("layout(location = ").append(loc++).append(") in uvec2 a_Position;\n");
		sb.append("layout(location = ").append(loc++).append(") in vec4 a_Color;\n");
		sb.append("layout(location = ").append(loc++).append(") in uvec2 a_TexCoord;\n");
		sb.append("layout(location = ").append(loc++).append(") in uvec4 a_LightAndData;\n");
		if (this.has("Normal")) sb.append("layout(location = ").append(loc++).append(") in vec3 Normal;\n");
		if (this.has("rs_Entity")) sb.append("layout(location = ").append(loc++).append(") in ivec2 rs_Entity;\n");
		if (this.has("rs_MidTexCoord")) sb.append("layout(location = ").append(loc++).append(") in vec2 rs_MidTexCoord;\n");
		if (this.has("rs_Tangent")) sb.append("layout(location = ").append(loc++).append(") in vec4 rs_Tangent;\n");
		if (this.has("rs_MidBlock")) sb.append("layout(location = ").append(loc++).append(") in vec4 rs_MidBlock;\n");

		// Per section: when it first appeared, in the time the push constants count in, or less than nought if it does not fade.
		if (this.fades(used)) sb.append("uniform isamplerBuffer u_SectionTimeInfo;\n");

		sb.append(HostAdapter.matrixGlobals());
		sb.append(HostAdapter.VERTEX_GLOBALS);
		this.appendConstants(sb);
		if (!this.entityColorVarying) sb.append("vec4 rs_EntityColor = vec4(0.0);\n");
		return sb.toString();
	}

	@Override
	public String vertexInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(1536);
		this.appendMatrixInit(sb, used);

		// Positions: three 20-bit coordinates covering [-8, 24) blocks around the section's origin,
		// split over two words. The section's place in its region is part of the fourth attribute.
		sb.append("""
				uvec3 rs_posHi = (uvec3(a_Position.x) >> uvec3(0u, 10u, 20u)) & 0x3FFu;
				uvec3 rs_posLo = (uvec3(a_Position.y) >> uvec3(0u, 10u, 20u)) & 0x3FFu;
				vec3 rs_sectionPos = vec3((rs_posHi << 10u) | rs_posLo) * (32.0 / 1048576.0) - 8.0;
				vec3 rs_sectionOrigin = vec3((uvec3(a_LightAndData.w) >> uvec3(5u, 0u, 2u)) & uvec3(7u, 3u, 7u)) * 16.0;
			""");
		sb.append("\trs_Vertex = vec4(rs_sectionPos + rs_sectionOrigin + u_RegionOffset")
			.append(this.c.sodiumCameraOffset ? " - u_CameraOffset" : "").append(", 1.0);\n");

		String normal = this.has("Normal") ? "Normal" : "vec3(0.0, 1.0, 0.0)";
		sb.append("\trs_Normal = ").append(normal).append(";\n");
		sb.append("\trs_vaNormal = ").append(normal).append(";\n");
		sb.append("\trs_Color = a_Color;\n");

		// Texture coordinates: 15 bits, plus one bit saying to which side they were nudged when quantised.
		sb.append("""
				vec2 rs_uvBias = mix(vec2(-1.0), vec2(1.0), bvec2(a_TexCoord >> 15u));
				rs_MultiTexCoord0 = vec4(rs_uvBias * u_TexCoordShrink + vec2(a_TexCoord & 0x7FFFu) / 32768.0, 0.0, 1.0);
				rs_MultiTexCoord1 = vec4(vec2(a_LightAndData.xy) - 8.0, 0.0, 1.0);
				rs_MultiTexCoord2 = rs_MultiTexCoord1;
				rs_MultiTexCoord3 = vec4(0.0, 0.0, 0.0, 1.0);
				rs_OverlayUV = vec4(0.0, 10.0, 0.0, 1.0);
			""");
		if (this.entityColorVarying) sb.append("\trs_EntityColor = vec4(0.0);\n");

		sb.append("\trs_mc_Entity = ").append(this.has("rs_Entity") ? "vec4(vec2(rs_Entity), 0.0, 1.0)" : "vec4(-1.0, 0.0, 0.0, 1.0)").append(";\n");
		sb.append("\trs_mc_midTexCoord = ").append(this.has("rs_MidTexCoord") ? "vec4(rs_MidTexCoord, 0.0, 1.0)" : "rs_MultiTexCoord0").append(";\n");
		sb.append("\trs_at_tangent = ").append(this.has("rs_Tangent") ? "rs_Tangent" : "vec4(1.0, 0.0, 0.0, 1.0)").append(";\n");
		sb.append("\trs_at_midBlock = ").append(this.has("rs_MidBlock") ? "rs_MidBlock * 127.0" : "vec4(0.0)").append(";\n");
		if (this.fades(used)) {
			sb.append("""
					int rs_appeared = texelFetch(u_SectionTimeInfo, int(u_RegionID * 256u + uint(a_LightAndData.w))).r;
					rs_mc_chunkFade = rs_appeared < 0 ? 1.0 : clamp(float(u_CurrentTime - rs_appeared) * u_FadePeriodInv, 0.0, 1.0);
				""");
		} else {
			sb.append("\trs_mc_chunkFade = -1.0;\n");
		}
		return sb.toString();
	}

	/** Whether the program asks how far each section has faded in, and Sodium keeps what it takes to tell. */
	private boolean fades(Set<String> used) {
		return this.c.sodiumFade && used.contains("rs_mc_chunkFade");
	}

	@Override
	public String vertexPost(Set<String> used) {
		return "";
	}

	@Override
	public String fragmentDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(1024);
		sb.append(this.globalsBlock);
		sb.append(HostAdapter.matrixGlobals());
		this.appendConstants(sb);
		return sb.toString();
	}

	@Override
	public String fragmentInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(512);
		for (String u : used) {
			if (u.startsWith("rs_ModelView") || u.startsWith("rs_Projection") || u.startsWith("rs_NormalMatrix") || u.startsWith("rs_TextureMatrix")) {
				this.appendMatrixInit(sb, used);
				break;
			}
		}
		return sb.toString();
	}

	@Override
	public List<ExtraVarying> extraVaryings(Set<String> usedVertex, Set<String> usedFragment) {
		List<ExtraVarying> list = new ArrayList<>(1);
		this.entityColorVarying = usedFragment.contains("rs_EntityColor");
		if (this.entityColorVarying) list.add(new ExtraVarying("vec4", "rs_EntityColor", false));
		return list;
	}
}
