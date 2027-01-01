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

	private void matrixInit(StringBuilder sb, Set<String> used) {
		if (this.c.shadow) {
			sb.append("\trs_ModelViewMatrix = ${frame:rsShadowFromView} * ModelViewMat;\n");
			sb.append("\trs_ProjectionMatrix = ${frame:shadowProjection};\n");
		} else {
			sb.append("\trs_ModelViewMatrix = ${frame:rsViewBob} * ModelViewMat;\n");
			sb.append("\trs_ProjectionMatrix = RS_TO_GL_CLIP * (ProjMat * ${frame:rsViewBobInverse});\n");
		}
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

	/** Whether Scoria says which blocks are leaves and how much shade there is: later versions do. */
	private boolean says(String function) {
		return this.source.vertex().contains(function + "(");
	}

	/**
	 * How much darker a corner is for the hills and trees between it and the sun or moon, which Scoria knows without a shadow map. Only as
	 * far as the pack's own shadow map does not reach: it comes in slowly over the outer half of the map, and without a map from the
	 * game's render distance on; and nowhere before that. The pack takes it for the colour of the block, so it also dims the light of the sky: hence never all of
	 * it, less at night, and little in rain and while the sun is low, when a pack has soft shadows or none.
	 */
	private static final String SHADE = """
		float rs_distantShade(mat4 shadowView, mat4 shadowClip, float sunAngle, float rain) {
			vec3 toLight = vec3(shadowView[0][2], shadowView[1][2], shadowView[2][2]);
			float strength = (sunAngle < 0.5 ? 0.6 : 0.4) * mix(0.35, 1.0, smoothstep(0.02, 0.35, toLight.y)) * (1.0 - 0.7 * rain);
		#if RS_SHADOW_MAP
		#if RS_COARSE_MAP
			// What is not in the map gets its shade from here at once.
			if (scoria_kind() == 1)
		#endif
			{
				vec2 inMap = abs((shadowClip * (shadowView * vec4(scoria_position, 1.0))).xy);
				strength *= smoothstep(0.45, 0.97, max(inMap.x, inMap.y));
			}
		#endif
			// The game's own terrain has none of it: it comes in slowly from where that ends.
			float begins = float(scoria_camera.w) * 16.0;
			strength *= smoothstep(0.8 * begins, 2.0 * begins, length(scoria_position));
			return pow(1.0 - strength * (1.0 - scoria_shade(toLight)), 1.0 / 2.2);
		}
		""";

	/**
	 * Whether only leaves of distant terrain go into the shadow map. Under a coarse one ({@code ShadowSettings.coarse}) the ground gets
	 * crawling dark bands from its own steps; woods without their shadows would be far too bright.
	 */
	private boolean groundLeftOut() {
		return this.c.coarseShadowMap && this.says("scoria_kind") && this.says("scoria_shade");
	}

	@Override
	public String vertexFunctions() {
		if (this.c.shadow || !this.says("scoria_shade")) return this.source.vertex();
		return this.source.vertex() + "\n#define RS_SHADOW_MAP " + (this.c.shadowMap ? 1 : 0)
			+ "\n#define RS_COARSE_MAP " + (this.groundLeftOut() ? 1 : 0) + "\n" + SHADE;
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
		if (this.c.shadow && water) {
			// All of it, as of the game's own: what counts is the colour the light takes on, and the surface is turned to the light.
		} else if (this.c.shadow) {
			// Only the sides turned away from the light: whatever a ray passes through it leaves by one of them, and the wide sides of
			// distant ground, bent as packs bend their shadow maps, would throw shadows on themselves.
			String plant = this.says("scoria_kind") ? "scoria_kind() != 2 && " : "";
			sb.append("\tif (").append(plant).append("(mat3(${frame:shadowModelView}) * rs_Normal).z > 0.0) rs_unwanted = true;\n");
			if (this.groundLeftOut()) sb.append("\tif (scoria_kind() != 1) rs_unwanted = true;\n");
		} else if (!water && this.says("scoria_shade")) {
			sb.append("\trs_Color.rgb *= rs_distantShade(${frame:shadowModelView}, ${frame:shadowProjection}, ${frame:sunAngle}, ${frame:rainStrength});\n");
		}
		sb.append("\trs_mc_Entity = vec4(").append(this.c.waterId).append(water ? ".0, 1.0, 0.0, 1.0);\n" : ".0, 0.0, 0.0, 1.0);\n");
		if (!water && this.says("scoria_kind")) {
			sb.append("\trs_mc_Entity.x = scoria_kind() == 1 ? ").append(this.c.leavesId).append(".0 : scoria_kind() == 2 ? ").append(this.c.plantId).append(".0 : -1.0;\n");
		}
		// In 64ths of a block, from the corner to the middle of its block: the surface of water lies 25 above that.
		sb.append(water ? "\trs_at_midBlock = vec4(0.0, -25.0, 0.0, 0.0);\n" : "\trs_at_midBlock = vec4(0.0);\n");
		if (this.entityColorVarying) sb.append("\trs_EntityColor = vec4(0.0);\n");
		return sb.toString();
	}

	/**
	 * Scoria draws what is solid into a depth of its own, with another near plane than the game's, and turns it into the game's afterwards. Its
	 * projection says so, but some packs multiply by {@code gbufferProjection} themselves, which is the game's. So the depth is
	 * worked out anew from how far off the corner is, whichever of the two the pack took. In a perspective the depth is a line in {@code w};
	 * its slope is taken from whole rows, because the projection also holds the swaying of the view. A pack that draws without
	 * perspective is left alone.
	 */
	private static final String OWN_DEPTH = """
			if (gl_Position.w != 1.0) {
				vec4 rs_depthRow = transpose(rs_ProjectionMatrix)[2], rs_awayRow = transpose(rs_ProjectionMatrix)[3];
				float rs_slope = dot(rs_depthRow.xyz, rs_awayRow.xyz) / dot(rs_awayRow.xyz, rs_awayRow.xyz);
				gl_Position.z = rs_slope * gl_Position.w + rs_depthRow.w - rs_slope * rs_awayRow.w;
			}
		""";

	@Override
	public String vertexPost(Set<String> used) {
		// Every corner on one point outside the view: nothing of the side is drawn.
		return (this.c.shadow ? "" : OWN_DEPTH) + "\tif (rs_unwanted) gl_Position = vec4(2.0, 2.0, 2.0, 1.0);\n";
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

	/**
	 * What a pack reads as the depth of the pixel is the depth the game would have there, for the reason given at {@link #OWN_DEPTH}: packs
	 * work out the place of the pixel in the world from it and {@code gbufferProjectionInverse}. With Scoria's own depth that place lay some 20
	 * times too far off, outside the shadow map, and no distant terrain had a shadow on it. {@code gl_FragCoord.w} is one over how far off it is.
	 */
	static final String GAME_DEPTH = """
			if (gl_FragCoord.w != 1.0) rs_FragCoord.z = 0.5 - 0.5 * ${frame:gbufferProjection}[2][2] + 0.5 * ${frame:gbufferProjection}[3][2] * gl_FragCoord.w;
		""";

	@Override
	public String fragmentInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(512);
		sb.append("\tscoria_leaveToTheGame();\n");
		if (!this.c.shadow && used.contains("rs_FragCoord")) sb.append(GAME_DEPTH);
		// The game's own blocks are in the shadow map already.
		if (this.c.shadow) sb.append("\tif (scoria_gameDrawsAt(scoria_block())) discard;\n");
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
