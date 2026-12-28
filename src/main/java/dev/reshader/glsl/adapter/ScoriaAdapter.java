package dev.reshader.glsl.adapter;

import dev.reshader.glsl.VertexAdapter;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Adapter for the distant terrain of Scoria. How a vertex is unpacked and what a pixel shows is Scoria's own shader
 * code, handed over by it at run time (see {@code ScoriaCompat}); here it is only tied to what packs read.
 *
 * <p>A side of distant terrain may cover many blocks, with the block's texture repeated over it. No texture coordinate
 * says that, so every read of the block texture in the pack's fragment stage becomes a call of Scoria's function.
 */
public final class ScoriaAdapter implements VertexAdapter {
	private final HostAdapter.Config c;
	private final Source source;
	private boolean entityColorVarying;

	/** What Scoria hands over. */
	public record Source(List<String> varyings, String vertex, String fragment) {
	}

	public ScoriaAdapter(HostAdapter.Config config, Source source) {
		this.c = config;
		this.source = source;
	}

	@Override
	public String albedoSampler() {
		return this.c.albedoSampler;
	}

	@Override
	public String lightmapSampler() {
		return this.c.lightmapSampler;
	}

	@Override
	public boolean readsAlbedo() {
		return true;
	}

	@Override
	public String albedoRead() {
		return "scoria_texel()";
	}

	private static final String BLOCKS = """
		layout(std140) uniform DynamicTransforms { mat4 ModelViewMat; mat4 TextureMat; vec4 ColorModulator; vec3 ModelOffset; };
		layout(std140) uniform Projection { mat4 ProjMat; };
		uniform sampler2D Sampler1;
		""";

	private void constants(StringBuilder sb) {
		sb.append("const float rs_AlphaTestRef = ").append(this.c.alphaTestRef).append(";\n");
		sb.append("const int rs_RenderStage = ").append(this.c.renderStage).append(";\n");
	}

	private static void matrixInit(StringBuilder sb, Set<String> used) {
		sb.append("\trs_ModelViewMatrix = ${frame:rsViewBob} * ModelViewMat;\n");
		sb.append("\trs_ProjectionMatrix = RS_TO_GL_CLIP * (ProjMat * ${frame:rsViewBobInverse});\n");
		sb.append("\trs_NormalMatrix = mat3(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ModelViewMatrixInverse")) sb.append("\trs_ModelViewMatrixInverse = inverse(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ProjectionMatrixInverse")) sb.append("\trs_ProjectionMatrixInverse = inverse(rs_ProjectionMatrix);\n");
		if (used.contains("rs_ModelViewProjectionMatrix")) sb.append("\trs_ModelViewProjectionMatrix = rs_ProjectionMatrix * rs_ModelViewMatrix;\n");
		sb.append("\trs_TextureMatrix0 = mat4(1.0);\n");
	}

	@Override
	public String vertexDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(8192);
		sb.append(BLOCKS);
		sb.append("bool rs_unwanted;\n");
		sb.append(HostAdapter.matrixGlobals());
		sb.append(HostAdapter.VERTEX_GLOBALS);
		this.constants(sb);
		if (!this.entityColorVarying) sb.append("vec4 rs_EntityColor = vec4(0.0);\n");
		return sb.toString();
	}

	@Override
	public String vertexFunctions() {
		return this.source.vertex();
	}

	/**
	 * What a pack is told of a corner is what it is told of the game's own terrain there, or a line shows in the water where the two
	 * meet. A picture that is repeated over a side runs on past its end in the atlas: right for how fast it changes from pixel to pixel,
	 * and read by nobody, since every read of the texture is Scoria's own ({@link #albedoRead}).
	 */
	@Override
	public String vertexInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(2048);
		matrixInit(sb, used);
		sb.append("""
				rs_unwanted = !scoria_vertex();
				rs_Vertex = vec4(scoria_position, 1.0);
				rs_Normal = scoria_normal();
				rs_vaNormal = rs_Normal;
				rs_Color = scoria_unshaded();
				rs_MultiTexCoord0 = vec4(scoria_picture.z > 0.0 ? scoria_picture.xy + scoria_inPicture * scoria_picture.zw : scoria_place, 0.0, 1.0);
				rs_MultiTexCoord1 = vec4(vec2(scoria_light), 0.0, 1.0);
				rs_MultiTexCoord2 = rs_MultiTexCoord1;
				rs_MultiTexCoord3 = vec4(0.0, 0.0, 0.0, 1.0);
				rs_OverlayUV = vec4(0.0, 10.0, 0.0, 1.0);
				rs_mc_midTexCoord = rs_MultiTexCoord0 - vec4(scoria_picture.zw * 0.5, 0.0, 0.0);
				rs_at_tangent = vec4(rs_Normal.z != 0.0 ? sign(rs_Normal.z) : rs_Normal.y != 0.0 ? 1.0 : 0.0, 0.0, -rs_Normal.x, -1.0);
				rs_mc_chunkFade = -1.0;
			""");
		// What is seen through is water as far as a pack is told: distant terrain does not say which block it is.
		boolean water = this.c.waterId != -1;
		// The second number is the kind of block, 1 for a fluid, as in TerrainContext.renderType.
		sb.append("\trs_mc_Entity = vec4(").append(this.c.waterId).append(water ? ".0, 1.0, 0.0, 1.0);\n" : ".0, 0.0, 0.0, 1.0);\n");
		// In 64ths of a block, from the corner to the middle of its block: the surface of water lies 25 above that.
		sb.append(water ? "\trs_at_midBlock = vec4(0.0, -25.0, 0.0, 0.0);\n" : "\trs_at_midBlock = vec4(0.0);\n");
		if (this.entityColorVarying) sb.append("\trs_EntityColor = vec4(0.0);\n");
		return sb.toString();
	}

	@Override
	public String vertexPost(Set<String> used) {
		// Every corner on one point outside the view: nothing of the side is drawn.
		return "\tif (rs_unwanted) gl_Position = vec4(2.0, 2.0, 2.0, 1.0);\n";
	}

	@Override
	public String fragmentDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(2048);
		sb.append(BLOCKS);
		sb.append(HostAdapter.matrixGlobals());
		this.constants(sb);
		return sb.toString();
	}

	@Override
	public String fragmentFunctions() {
		return this.source.fragment();
	}

	@Override
	public String fragmentInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(512);
		sb.append("\tscoria_leaveToTheGame();\n");
		for (String u : used) {
			if (u.startsWith("rs_ModelView") || u.startsWith("rs_Projection") || u.startsWith("rs_NormalMatrix") || u.startsWith("rs_TextureMatrix")) {
				matrixInit(sb, used);
				break;
			}
		}
		return sb.toString();
	}

	@Override
	public List<ExtraVarying> extraVaryings(Set<String> usedVertex, Set<String> usedFragment) {
		List<ExtraVarying> list = new ArrayList<>(8);
		this.entityColorVarying = usedFragment.contains("rs_EntityColor");
		if (this.entityColorVarying) list.add(new ExtraVarying("vec4", "rs_EntityColor", false));
		for (String varying : this.source.varyings()) {
			String[] words = varying.split(" ");
			list.add(new ExtraVarying(words[words.length - 2], words[words.length - 1], words.length == 3));
		}
		return list;
	}
}
