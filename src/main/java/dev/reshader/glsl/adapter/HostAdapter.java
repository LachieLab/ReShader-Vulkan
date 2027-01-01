package dev.reshader.glsl.adapter;

import dev.reshader.glsl.ClipSpace;
import dev.reshader.glsl.VertexAdapter;
import dev.reshader.terrain.HiddenNormals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Adapter for geometry drawn through the game's own vertex formats and uniform blocks
 * (entities, particles, sky, vanilla terrain, lines, ...). It is configured from the vertex
 * format elements and bind names of the pipeline being replaced, so it also covers most
 * pipelines added by other mods.
 */
public final class HostAdapter implements VertexAdapter {
	public enum Transform {
		/** DynamicTransforms uniform block (ModelViewMat, TextureMat, ColorModulator, ModelOffset). */
		DYNAMIC,
		/** Vanilla terrain with a per-section ChunkSection uniform block. */
		TERRAIN_UBO,
		/** Vanilla terrain with per-instance ChunkPosition/ChunkVisibility attributes. */
		TERRAIN_INSTANCED,
		/** Terrain drawn by Sodium's chunk renderer; handled by {@link SodiumAdapter}. */
		SODIUM
	}

	public static final class Config {
		/** Names of the vertex format elements available to the vertex shader. */
		public Set<String> elements = Set.of("Position");
		public Transform transform = Transform.DYNAMIC;
		/** The pipeline draws line segments that must be widened into quads. */
		public boolean lines;
		/** The overlay texture (Sampler1) is bound and UV1 holds overlay coordinates. */
		public boolean overlay;
		/** Vertex positions need ModelOffset added. */
		public boolean modelOffset;
		/** Multiply vertex colour by ColorModulator. */
		public boolean colorModulator = true;
		public String albedoSampler = "Sampler0";
		public String lightmapSampler = "Sampler2";
		public float alphaTestRef = 0.0f;
		public int renderStage;
		/** Constant normal used when the format has none. */
		public String defaultNormal = "vec3(0.0, 1.0, 0.0)";
		/** The format has no normal, and the positions have it in their lowest bits, see {@link HiddenNormals}. */
		public boolean hiddenNormal;
		/** Draw from the shadow light's point of view instead of the camera's. */
		public boolean shadow;
		/**
		 * The projection is the level's, which has the game's view bobbing in it. Not so for what is held in
		 * the hands: that has a projection of its own, and bobs in its model view already.
		 */
		public boolean viewBob = true;
		/** The vertex element the texture coordinates come from. */
		public String texCoord = "UV0";
		/**
		 * Whether TextureMat belongs to the texture the program reads. On a pipeline that lays the enchantment
		 * glint over what it draws, it moves the glint and not the texture underneath.
		 */
		public boolean textureMatrix = true;
		/**
		 * The same geometry is drawn a second time by another program, which only shows where both arrive at
		 * exactly the same depth.
		 */
		public boolean invariant;
		/**
		 * For the second draw that lays the enchantment glint over a thing: the alpha below which the thing's own
		 * texture (Sampler0 at UV0) cuts it away, where no glint belongs either. Nought leaves the test out.
		 */
		public float glintCutout;
		/** Sodium terrain: the declaration of its uniform block, when it could be read from Sodium's shaders. */
		public String sodiumGlobals;
		/** Distant terrain of Scoria. */
		public boolean scoria;
		/** Distant terrain: the pack's id of water where this is drawn as water, else -1. */
		public int waterId = -1;
		/** What the pack calls leaves and small plants, for distant terrain; -1 when it has no name for them. */
		public int leavesId = -1, plantId = -1;
		/** Whether the pack has a shadow map, for distant terrain. */
		public boolean shadowMap;
		/** Whether that map is too coarse for the steps of distant cliffs (ShadowSettings.coarse). */
		public boolean coarseShadowMap;
		/** Sodium terrain: the camera's position within its block is subtracted in the shader (Sodium 0.9.4 and later). */
		public boolean sodiumCameraOffset;
		/** Sodium terrain: the time each section appeared can be read, as Sodium does to fade new ones in. */
		public boolean sodiumFade;
	}

	private final Config c;

	public HostAdapter(Config config) {
		this.c = config;
	}

	private boolean has(String element) {
		return this.c.elements.contains(element);
	}

	private boolean terrain() {
		return this.c.transform != Transform.DYNAMIC;
	}

	@Override
	public String albedoSampler() {
		return this.c.albedoSampler;
	}

	@Override
	public String lightmapSampler() {
		return this.c.lightmapSampler;
	}

	private void appendHostBlocks(StringBuilder sb, boolean vertex, Set<String> used) {
		if (this.terrain()) {
			sb.append("layout(std140) uniform TerrainUniform { mat4 ModelViewMat; ivec2 TextureSize; };\n");
			if (vertex) {
				sb.append("layout(std140) uniform Globals { ivec3 CameraBlockPos; float GlintAlpha; vec3 CameraOffset; float GameTime; vec2 ScreenSize; int MenuBlurRadius; int UseRgss; };\n");
				if (this.c.transform == Transform.TERRAIN_UBO) {
					sb.append("layout(std140) uniform ChunkSection { ivec3 ChunkPosition; float ChunkVisibility; };\n");
				}
			}
		} else {
			sb.append("layout(std140) uniform DynamicTransforms { mat4 ModelViewMat; mat4 TextureMat; vec4 ColorModulator; vec3 ModelOffset; };\n");
			if (vertex && this.c.lines) {
				sb.append("layout(std140) uniform Globals { ivec3 CameraBlockPos; float GlintAlpha; vec3 CameraOffset; float GameTime; vec2 ScreenSize; int MenuBlurRadius; int UseRgss; };\n");
			}
		}

		sb.append("layout(std140) uniform Projection { mat4 ProjMat; };\n");
	}

	private static final String MATRIX_GLOBALS = """
		mat4 rs_ModelViewMatrix;
		mat4 rs_ModelViewMatrixInverse;
		mat4 rs_ProjectionMatrix;
		mat4 rs_ProjectionMatrixInverse;
		mat4 rs_ModelViewProjectionMatrix;
		mat3 rs_NormalMatrix;
		mat4 rs_TextureMatrix0;
		const mat4 rs_TextureMatrix1 = mat4(0.00390625, 0.0, 0.0, 0.0, 0.0, 0.00390625, 0.0, 0.0, 0.0, 0.0, 0.00390625, 0.0, 0.03125, 0.03125, 0.03125, 1.0);
		const mat4 rs_TextureMatrix2 = rs_TextureMatrix1;
		const vec3 rs_ChunkOffset = vec3(0.0);
		const int rs_EntityId = 0;
		const int rs_BlockEntityId = 0;
		const int rs_ItemId = 0;
		const int rs_InstanceId = 0;
		""";

	/** The matrices every geometry adapter assigns, and the step from the game's clip space to the one packs expect. */
	static String matrixGlobals() {
		return MATRIX_GLOBALS + "const mat4 RS_TO_GL_CLIP = " + ClipSpace.toGlGlsl() + ";\n";
	}

	/** The per-vertex inputs every geometry adapter assigns before the pack's main() runs. */
	static final String VERTEX_GLOBALS = """
		vec4 rs_Vertex;
		vec3 rs_Normal;
		vec3 rs_vaNormal;
		vec4 rs_Color;
		vec4 rs_MultiTexCoord0;
		vec4 rs_MultiTexCoord1;
		vec4 rs_MultiTexCoord2;
		vec4 rs_MultiTexCoord3;
		vec4 rs_OverlayUV;
		vec4 rs_mc_Entity;
		vec4 rs_mc_midTexCoord;
		vec4 rs_at_tangent;
		vec4 rs_at_midBlock;
		float rs_mc_chunkFade;
		const vec4 rs_at_velocity = vec4(0.0);
		const vec4 rs_SecondaryColor = vec4(0.0);
		const float rs_FogCoord = 0.0;
		""";

	private void appendMatrixInit(StringBuilder sb, Set<String> used) {
		if (this.c.shadow) {
			// The game's matrices lead to the camera's view space; from there it is one step to the light's.
			sb.append("\trs_ModelViewMatrix = ${frame:rsShadowFromView} * ModelViewMat;\n");
			sb.append("\trs_ProjectionMatrix = ${frame:shadowProjection};\n");
		} else if (this.c.viewBob) {
			// Together the same as the game's two; apart, the way packs expect them, see FrameUniforms.
			sb.append("\trs_ModelViewMatrix = ${frame:rsViewBob} * ModelViewMat;\n");
			sb.append("\trs_ProjectionMatrix = RS_TO_GL_CLIP * (ProjMat * ${frame:rsViewBobInverse});\n");
		} else {
			sb.append("\trs_ModelViewMatrix = ModelViewMat;\n");
			sb.append("\trs_ProjectionMatrix = RS_TO_GL_CLIP * ProjMat;\n");
		}
		sb.append("\trs_NormalMatrix = mat3(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ModelViewMatrixInverse")) sb.append("\trs_ModelViewMatrixInverse = inverse(rs_ModelViewMatrix);\n");
		if (used.contains("rs_ProjectionMatrixInverse")) {
			sb.append(this.c.shadow ? "\trs_ProjectionMatrixInverse = ${frame:shadowProjectionInverse};\n" : "\trs_ProjectionMatrixInverse = inverse(rs_ProjectionMatrix);\n");
		}
		if (used.contains("rs_ModelViewProjectionMatrix")) sb.append("\trs_ModelViewProjectionMatrix = rs_ProjectionMatrix * rs_ModelViewMatrix;\n");
		sb.append(this.terrain() || !this.c.textureMatrix ? "\trs_TextureMatrix0 = mat4(1.0);\n" : "\trs_TextureMatrix0 = TextureMat;\n");
	}

	@Override
	public String vertexDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(2048);
		this.appendHostBlocks(sb, true, used);

		int loc = 0;
		sb.append("layout(location = ").append(loc++).append(") in vec3 Position;\n");
		if (this.has("Color")) sb.append("layout(location = ").append(loc++).append(") in vec4 Color;\n");
		if (this.has("UV0")) sb.append("layout(location = ").append(loc++).append(") in vec2 UV0;\n");
		if (this.has("UV1") && this.c.overlay) sb.append("layout(location = ").append(loc++).append(") in ivec2 UV1;\n");
		if (this.has("UV2")) sb.append("layout(location = ").append(loc++).append(") in ivec2 UV2;\n");
		if (!this.c.texCoord.equals("UV0") && this.has(this.c.texCoord)) sb.append("layout(location = ").append(loc++).append(") in vec2 ").append(this.c.texCoord).append(";\n");
		if (this.has("Normal")) sb.append("layout(location = ").append(loc++).append(") in vec3 Normal;\n");
		if (this.has("LineWidth") && this.c.lines) sb.append("layout(location = ").append(loc++).append(") in float LineWidth;\n");
		if (this.c.transform == Transform.TERRAIN_INSTANCED) {
			sb.append("layout(location = ").append(loc++).append(") in ivec3 ChunkPosition;\n");
			sb.append("layout(location = ").append(loc++).append(") in float ChunkVisibility;\n");
		}
		if (this.has("rs_Entity")) sb.append("layout(location = ").append(loc++).append(") in ivec2 rs_Entity;\n");
		if (this.has("rs_MidTexCoord")) sb.append("layout(location = ").append(loc++).append(") in vec2 rs_MidTexCoord;\n");
		if (this.has("rs_Tangent")) sb.append("layout(location = ").append(loc++).append(") in vec4 rs_Tangent;\n");
		if (this.has("rs_MidBlock")) sb.append("layout(location = ").append(loc++).append(") in vec4 rs_MidBlock;\n");

		if (this.c.overlay && this.has("UV1")) sb.append("uniform sampler2D Sampler1;\n");

		if (this.c.invariant) sb.append("invariant gl_Position;\n");
		sb.append(matrixGlobals());
		sb.append(VERTEX_GLOBALS);
		sb.append("const float rs_AlphaTestRef = ").append(this.c.alphaTestRef).append(";\n");
		sb.append("const int rs_RenderStage = ").append(this.c.renderStage).append(";\n");
		if (!this.usesEntityColorVarying(used, used)) sb.append("vec4 rs_EntityColor = vec4(0.0);\n");
		if (this.c.lines) sb.append("vec4 rs_lineEnd;\n");
		if (this.c.hiddenNormal) sb.append(HiddenNormals.GLSL);
		return sb.toString();
	}

	private String missingNormal() {
		return this.c.hiddenNormal ? "rs_hiddenNormal(Position)" : this.c.defaultNormal;
	}

	private String positionExpr() {
		return switch (this.c.transform) {
			case DYNAMIC -> this.c.modelOffset ? "Position + ModelOffset" : "Position";
			case TERRAIN_UBO, TERRAIN_INSTANCED -> "Position + vec3(ChunkPosition - CameraBlockPos) + CameraOffset";
			case SODIUM -> throw new IllegalStateException("Sodium terrain is not drawn through this adapter");
		};
	}

	@Override
	public String vertexInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(1024);
		this.appendMatrixInit(sb, used);

		if (this.runsMainTwice(used)) {
			// First invocation computes the far end of the segment, the second the vertex itself.
			sb.append("\trs_Vertex = vec4(").append(this.positionExpr()).append(" + Normal, 1.0);\n");
		} else {
			sb.append("\trs_Vertex = vec4(").append(this.positionExpr()).append(", 1.0);\n");
		}

		sb.append("\trs_Normal = ").append(this.has("Normal") && !this.c.lines ? "Normal" : this.missingNormal()).append(";\n");
		sb.append("\trs_vaNormal = ").append(this.has("Normal") ? "Normal" : this.missingNormal()).append(";\n");

		String color = this.has("Color") ? "Color" : "vec4(1.0)";
		if (this.c.colorModulator && !this.terrain()) color = color + " * ColorModulator";
		sb.append("\trs_Color = ").append(color).append(";\n");

		sb.append("\trs_MultiTexCoord0 = ").append(this.has(this.c.texCoord) ? "vec4(" + this.c.texCoord + ", 0.0, 1.0)" : "vec4(0.0, 0.0, 0.0, 1.0)").append(";\n");
		sb.append("\trs_MultiTexCoord1 = ").append(this.has("UV2") ? "vec4(vec2(UV2), 0.0, 1.0)" : "vec4(240.0, 240.0, 0.0, 1.0)").append(";\n");
		sb.append("\trs_MultiTexCoord2 = rs_MultiTexCoord1;\n");
		sb.append("\trs_MultiTexCoord3 = vec4(0.0, 0.0, 0.0, 1.0);\n");

		boolean overlay = this.c.overlay && this.has("UV1");
		sb.append("\trs_OverlayUV = ").append(overlay ? "vec4(vec2(UV1), 0.0, 1.0)" : "vec4(0.0, 10.0, 0.0, 1.0)").append(";\n");

		if (this.usesEntityColorVarying(used, used) || used.contains("rs_EntityColor")) {
			if (overlay) {
				sb.append("\tvec4 rs_overlay = texelFetch(Sampler1, UV1, 0);\n");
				sb.append("\trs_EntityColor = vec4(rs_overlay.rgb, 1.0 - rs_overlay.a);\n");
			} else {
				sb.append("\trs_EntityColor = vec4(0.0);\n");
			}
		}

		sb.append("\trs_mc_Entity = ").append(this.has("rs_Entity") ? "vec4(vec2(rs_Entity), 0.0, 1.0)" : "vec4(-1.0, 0.0, 0.0, 1.0)").append(";\n");
		sb.append("\trs_mc_midTexCoord = ").append(this.has("rs_MidTexCoord") ? "vec4(rs_MidTexCoord, 0.0, 1.0)" : "rs_MultiTexCoord0").append(";\n");
		sb.append("\trs_at_tangent = ").append(this.has("rs_Tangent") ? "rs_Tangent" : "vec4(1.0, 0.0, 0.0, 1.0)").append(";\n");
		// Stored as signed normalised bytes; packs expect 1/64 blocks in xyz and the light level in w.
		sb.append("\trs_at_midBlock = ").append(this.has("rs_MidBlock") ? "rs_MidBlock * 127.0" : "vec4(0.0)").append(";\n");
		// How far a newly built section has faded in, from nought to one; below nought where nothing fades.
		sb.append("\trs_mc_chunkFade = ").append(this.terrain() ? "ChunkVisibility" : "-1.0").append(";\n");
		return sb.toString();
	}

	/**
	 * Lines are widened by running the pack's main() for both ends of the segment, unless the
	 * pack reads the raw position itself, in which case it does its own widening.
	 */
	@Override
	public boolean runsMainTwice(Set<String> used) {
		return this.c.lines && this.has("Normal") && !used.contains("pack:vaPosition");
	}

	@Override
	public String vertexBetween(Set<String> used) {
		return "\trs_lineEnd = gl_Position;\n\trs_Vertex = vec4(" + this.positionExpr() + ", 1.0);\n";
	}

	@Override
	public String vertexPost(Set<String> used) {
		if (this.c.glintCutout > 0.0f) return "\trs_GlintBaseUV = UV0;\n";
		if (!this.runsMainTwice(used)) return "";

		// Screen-space line widening, equivalent to the game's own line shader. Operates on
		// OpenGL-convention clip coordinates; the depth conversion happens afterwards.
		String width = this.has("LineWidth") ? "LineWidth" : "1.0";
		return """
				{
					vec4 rs_start = gl_Position;
					if (rs_ProjectionMatrix[2][3] != 0.0) {
						const float RS_VIEW_SHRINK = 1.0 - (1.0 / 256.0);
						float rs_b = rs_ProjectionMatrix[3][2];
						rs_start = vec4(rs_start.xy * RS_VIEW_SHRINK, RS_VIEW_SHRINK * (rs_start.z - rs_b) + rs_b, rs_start.w * RS_VIEW_SHRINK);
						rs_lineEnd = vec4(rs_lineEnd.xy * RS_VIEW_SHRINK, RS_VIEW_SHRINK * (rs_lineEnd.z - rs_b) + rs_b, rs_lineEnd.w * RS_VIEW_SHRINK);
					}
					vec3 rs_ndc1 = rs_start.xyz / rs_start.w;
					vec3 rs_ndc2 = rs_lineEnd.xyz / rs_lineEnd.w;
					vec2 rs_dir = (rs_ndc2.xy - rs_ndc1.xy) * ScreenSize;
					rs_dir = dot(rs_dir, rs_dir) > 0.0 ? normalize(rs_dir) : vec2(1.0, 0.0);
					vec2 rs_offset = vec2(-rs_dir.y, rs_dir.x) * %s / ScreenSize;
					if (rs_offset.x < 0.0) rs_offset *= -1.0;
					if (gl_VertexIndex %% 2 == 0) {
						gl_Position = vec4((rs_ndc1 + vec3(rs_offset, 0.0)) * rs_start.w, rs_start.w);
					} else {
						gl_Position = vec4((rs_ndc1 - vec3(rs_offset, 0.0)) * rs_start.w, rs_start.w);
					}
				}
			""".formatted(width);
	}

	@Override
	public String fragmentDecls(Set<String> used) {
		StringBuilder sb = new StringBuilder(1024);
		this.appendHostBlocks(sb, false, used);
		sb.append(matrixGlobals());
		sb.append("const float rs_AlphaTestRef = ").append(this.c.alphaTestRef).append(";\n");
		sb.append("const int rs_RenderStage = ").append(this.c.renderStage).append(";\n");
		if (this.c.glintCutout > 0.0f && !this.c.albedoSampler.equals("Sampler0")) sb.append("uniform sampler2D Sampler0;\n");
		return sb.toString();
	}

	@Override
	public String fragmentInit(Set<String> used) {
		StringBuilder sb = new StringBuilder(512);
		// The glint's own program knows nothing of the texture underneath, and what that cuts away is not there to glint.
		if (this.c.glintCutout > 0.0f) sb.append("\tif (texture(Sampler0, rs_GlintBaseUV).a < ").append(this.c.glintCutout).append(") discard;\n");
		boolean matrices = false;
		for (String u : used) {
			if (u.startsWith("rs_ModelView") || u.startsWith("rs_Projection") || u.startsWith("rs_NormalMatrix") || u.startsWith("rs_TextureMatrix")) {
				matrices = true;
				break;
			}
		}
		if (matrices) this.appendMatrixInit(sb, used);
		return sb.toString();
	}

	private boolean usesEntityColorVarying(Set<String> usedVertex, Set<String> usedFragment) {
		return this.entityColorVarying;
	}

	private boolean entityColorVarying;

	@Override
	public List<ExtraVarying> extraVaryings(Set<String> usedVertex, Set<String> usedFragment) {
		List<ExtraVarying> list = new ArrayList<>(1);
		this.entityColorVarying = usedFragment.contains("rs_EntityColor");
		if (this.entityColorVarying) list.add(new ExtraVarying("vec4", "rs_EntityColor", false));
		if (this.c.glintCutout > 0.0f) list.add(new ExtraVarying("vec2", "rs_GlintBaseUV", false));
		return list;
	}
}
