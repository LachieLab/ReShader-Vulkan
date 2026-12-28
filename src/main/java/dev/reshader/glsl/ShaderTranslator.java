package dev.reshader.glsl;

import dev.reshader.uniform.BuiltinUniforms;
import dev.reshader.uniform.Std140;
import dev.reshader.uniform.UniformBlock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.IntUnaryOperator;

/**
 * Rewrites a (preprocessed) OptiFine/Iris-style shader program into GLSL 450 that the game's
 * shaderc-based pipeline compiler accepts for both the Vulkan and OpenGL backends.
 *
 * <p>The main jobs are: replacing fixed-function built-ins with values supplied by a
 * {@link VertexAdapter}, moving loose uniforms into shared std140 blocks, giving every stage
 * interface variable an explicit location, mapping fragment outputs onto the attachments of
 * the target render pass, and converting between the OpenGL depth conventions packs assume and
 * the reverse-Z, zero-to-one convention the game renders with.
 */
public final class ShaderTranslator {
	public enum Stage { VERTEX, FRAGMENT }

	/** Inputs of a translation. */
	public static final class Options {
		public String name = "program";
		public VertexAdapter adapter;
		/** colortex index written by gl_FragData[i] / output i. */
		public int[] drawBuffers = {0};
		/** Maps a colortex index to a fragment output location, or -1 when it is not attached. */
		public IntUnaryOperator attachmentLocation = i -> i;
		/** Pack-defined custom uniforms (shaders.properties), or null. */
		public UniformBlock customUniforms;
		/** When true, texture/gtexture/tex and lightmap resolve to the host pipeline's textures. */
		public boolean hasHostTextures;
		/** Resolves "shadow" to shadowtex1 instead of shadowtex0 (set when the pack also uses watershadow). */
		public boolean shadowIsTex1;
		/** Alpha test reference applied after the fragment main(), or NaN for none. */
		public float alphaTest = Float.NaN;
		/**
		 * The program draws into a shadow map, whose depth is stored in the OpenGL convention (zero at
		 * the near plane) instead of the game's reversed one.
		 */
		public boolean shadowPass;
		/**
		 * The texture of three dimensions bound to a sampler, by the pack's name for the sampler, or null.
		 * The renderer has no such textures; they are held as atlases of their slices, and the code
		 * that reads them has to know how those are laid out.
		 */
		public Function<String, Volume> volume = name -> null;
		/** Whether the pack gives a sampler, by the name it is bound under, a texture of its own in this program's stage. */
		public Predicate<String> ownTexture = name -> false;
	}

	/** A texture of three dimensions held as an atlas of its slices, {@code columns} of them per row. */
	public record Volume(int width, int height, int depth, int columns, boolean blur, boolean clamp) {
		static final Volume NONE = new Volume(1, 1, 1, 1, false, true);
	}

	/** Output of a translation. */
	public static final class Result {
		public String vertex;
		public String fragment;
		/** Binding name to GLSL sampler type, for every sampler either stage declares. */
		public final Map<String, String> samplers = new LinkedHashMap<>();
		/** Pack sampler names that have no known source (candidates for custom textures). */
		public final Set<String> unknownSamplers = new LinkedHashSet<>();
		public boolean usesFrameBlock;
		public boolean usesCustomBlock;
		public boolean writesDepth;
		/** Fragment output locations that are actually declared. */
		public final Set<Integer> writtenLocations = new LinkedHashSet<>();
		public final Set<String> unknownUniforms = new LinkedHashSet<>();
		/** Samplers, by the name they are bound under, that the pack reads as textures of three dimensions. */
		public final Set<String> volumeSamplers = new LinkedHashSet<>();
	}

	private static final class Varying {
		String name;
		String type;
		int arraySize; // 0 = not an array
		boolean flat;
		boolean noperspective;
		boolean centroid;
		int location;

		/** How many locations the varying takes up: one per matrix column, for each element. */
		int slots() {
			return typeSlots(this.type) * Math.max(1, this.arraySize);
		}

		boolean needsFlat() {
			return this.type.startsWith("i") || this.type.startsWith("u") || this.type.startsWith("b") || this.type.startsWith("d");
		}
	}

	/** A member of a struct the pack defines. */
	private record Member(String type, String name, int arraySize) {
	}

	private static int typeSlots(String type) {
		int mat = type.indexOf("mat");
		if (mat >= 0 && mat <= 1 && type.length() > mat + 3) {
			char columns = type.charAt(mat + 3);
			if (columns >= '2' && columns <= '4') return columns - '0';
		}
		return 1;
	}

	private static final class Output {
		String name;
		String type;
		int index;
	}

	private static final class GlobalVar {
		String type;
		String name;
		String arraySize;
		/** Initialiser placed on the declaration (constant expressions only), or null. */
		String declInit;
		/** Assignment run at the start of the wrapper main, or null. */
		String runtimeInit;
	}

	private static final class StageState {
		final Stage stage;
		int version = 120;
		List<GlobalParser.Item> items;
		final Set<String> used = new LinkedHashSet<>();
		final Map<String, Varying> varyings = new LinkedHashMap<>();
		final List<Output> outputs = new ArrayList<>();
		final Map<String, String> samplerDecls = new LinkedHashMap<>(); // binding -> type
		final Map<String, String> samplerRenames = new HashMap<>(); // pack name -> binding
		final Set<String> shadowSamplers = new HashSet<>();
		/** The names of function parameters that are comparing samplers, each as the token it is declared by. */
		final Set<Tok> shadowParameters = Collections.newSetFromMap(new IdentityHashMap<>());
		/** Functions written once for a comparing sampler and once for a plain one: which parameter is that sampler. */
		final Map<String, Integer> comparingOverloads = new HashMap<>();
		/** Uniforms the pack declares as samplers of three dimensions, by the pack's name for them. */
		final Set<String> volumeUniforms = new LinkedHashSet<>();
		final Set<String> frameVisible = new LinkedHashSet<>();
		final Set<String> customVisible = new LinkedHashSet<>();
		final List<GlobalVar> globals = new ArrayList<>();
		final Map<String, String> identRenames = new HashMap<>();
		/** The members of the structs the pack defines, by the struct's name. */
		final Map<String, List<Member>> structs = new HashMap<>();
		/** Varyings of a struct type, which travel between the stages member by member: name to type. */
		final Map<String, String> structVaryings = new LinkedHashMap<>();
		/** The statements that move the members of those between the varyings and the struct. */
		final List<String> structCopies = new ArrayList<>();
		final Set<Integer> fragDataIndices = new LinkedHashSet<>();
		final Set<Integer> texCoordIndices = new LinkedHashSet<>();
		boolean hasMain;
		boolean usesFrame;
		boolean usesCustom;
		boolean writesDepth;

		StageState(Stage stage) {
			this.stage = stage;
		}
	}

	/** Identifiers that are legal in old GLSL versions but reserved in 4.50. */
	private static final Set<String> NEW_KEYWORDS = Set.of(
		"sample", "patch", "filter", "input", "output", "active", "common", "partition", "resource", "fixed",
		"half", "superp", "subroutine", "precise", "smooth", "flat", "noperspective", "centroid", "layout", "uint",
		"uvec2", "uvec3", "uvec4", "texture", "sampler", "image", "buffer", "shared", "packed", "std140", "volatile",
		"restrict", "readonly", "writeonly", "coherent", "atomic_uint", "double", "dvec2", "dvec3", "dvec4"
	);

	private static final Map<String, String> TEXTURE_FUNCTIONS = Map.ofEntries(
		Map.entry("texture2D", "texture"),
		Map.entry("texture2DLod", "textureLod"),
		Map.entry("texture2DProj", "textureProj"),
		Map.entry("texture2DProjLod", "textureProjLod"),
		Map.entry("texture2DGrad", "textureGrad"),
		Map.entry("texture2DGradARB", "textureGrad"),
		Map.entry("texture2DLodOffset", "textureLodOffset"),
		Map.entry("texture2DOffset", "textureOffset"),
		Map.entry("texture3D", "texture"),
		Map.entry("texture3DLod", "textureLod"),
		Map.entry("textureCube", "texture"),
		Map.entry("textureCubeLod", "textureLod"),
		Map.entry("texelFetch2D", "texelFetch"),
		Map.entry("texelFetch3D", "texelFetch"),
		Map.entry("shadow2D", "rs_shadow2D"),
		Map.entry("shadow2DLod", "rs_shadow2DLod"),
		Map.entry("shadow2DProj", "rs_shadow2DProj")
	);

	private static final Map<String, String> SHADOW_CALLS = Map.of(
		"texture", "rs_shadowTexture",
		"textureLod", "rs_shadowTextureLod",
		"textureGrad", "rs_shadowTextureGrad",
		"textureOffset", "rs_shadowTextureOffset",
		"textureLodOffset", "rs_shadowTextureLodOffset",
		"textureProj", "rs_shadowTextureProj",
		"textureGather", "rs_shadowTextureGather"
	);

	/** Sampling functions taking a texel offset, with the position of that argument. */
	private static final Map<String, Integer> OFFSET_ARGUMENTS = Map.of(
		"textureOffset", 2,
		"textureLodOffset", 3,
		"texelFetchOffset", 3
	);

	private static final Set<String> OFFSET_CONSTRUCTORS = Set.of("int", "ivec2", "ivec3", "ivec4");

	/** Words that can stand in front of a name without making it the declaration of a variable. */
	private static final Set<String> NOT_A_TYPE = Set.of(
		"return", "else", "do", "case", "in", "out", "inout", "const", "uniform", "varying", "attribute", "flat", "smooth",
		"noperspective", "centroid", "highp", "mediump", "lowp", "precise", "invariant", "struct", "layout", "discard"
	);

	private static final Map<String, String> VERTEX_BUILTINS = Map.ofEntries(
		Map.entry("gl_Vertex", "rs_Vertex"),
		Map.entry("gl_Normal", "rs_Normal"),
		Map.entry("gl_Color", "rs_Color"),
		Map.entry("gl_SecondaryColor", "rs_SecondaryColor"),
		Map.entry("gl_MultiTexCoord0", "rs_MultiTexCoord0"),
		Map.entry("gl_MultiTexCoord1", "rs_MultiTexCoord1"),
		Map.entry("gl_MultiTexCoord2", "rs_MultiTexCoord2"),
		Map.entry("gl_MultiTexCoord3", "rs_MultiTexCoord3"),
		Map.entry("gl_MultiTexCoord4", "rs_MultiTexCoord3"),
		Map.entry("gl_MultiTexCoord5", "rs_MultiTexCoord3"),
		Map.entry("gl_MultiTexCoord6", "rs_MultiTexCoord3"),
		Map.entry("gl_MultiTexCoord7", "rs_MultiTexCoord3"),
		Map.entry("gl_FogCoord", "rs_FogCoord"),
		Map.entry("gl_FrontColor", "rs_FrontColor"),
		Map.entry("gl_BackColor", "rs_BackColor"),
		Map.entry("gl_FrontSecondaryColor", "rs_FrontSecondaryColor"),
		Map.entry("gl_BackSecondaryColor", "rs_BackSecondaryColor"),
		Map.entry("gl_FogFragCoord", "rs_FogFragCoord"),
		Map.entry("gl_ClipVertex", "rs_ClipVertex"),
		Map.entry("gl_VertexID", "gl_VertexIndex"),
		Map.entry("gl_InstanceID", "gl_InstanceIndex"),
		Map.entry("ftransform", "rs_ftransform")
	);

	private static final Map<String, String> FRAGMENT_BUILTINS = Map.ofEntries(
		Map.entry("gl_FragColor", "rs_FragData0"),
		Map.entry("gl_FragCoord", "rs_FragCoord"),
		Map.entry("gl_FragDepth", "rs_FragDepth"),
		Map.entry("gl_Color", "rs_FrontColor"),
		Map.entry("gl_SecondaryColor", "rs_FrontSecondaryColor"),
		Map.entry("gl_FogFragCoord", "rs_FogFragCoord")
	);

	private static final Map<String, String> COMMON_BUILTINS = Map.ofEntries(
		Map.entry("gl_ModelViewMatrix", "rs_ModelViewMatrix"),
		Map.entry("gl_ModelViewMatrixInverse", "rs_ModelViewMatrixInverse"),
		Map.entry("gl_ProjectionMatrix", "rs_ProjectionMatrix"),
		Map.entry("gl_ProjectionMatrixInverse", "rs_ProjectionMatrixInverse"),
		Map.entry("gl_ModelViewProjectionMatrix", "rs_ModelViewProjectionMatrix"),
		Map.entry("gl_NormalMatrix", "rs_NormalMatrix"),
		Map.entry("gl_Fog", "rs_Fog")
	);

	/** Uniforms whose value depends on the draw rather than the frame; the adapter supplies them. */
	private static final Map<String, String> DYNAMIC_UNIFORMS = Map.ofEntries(
		Map.entry("modelViewMatrix", "rs_ModelViewMatrix"),
		Map.entry("modelViewMatrixInverse", "rs_ModelViewMatrixInverse"),
		Map.entry("projectionMatrix", "rs_ProjectionMatrix"),
		Map.entry("projectionMatrixInverse", "rs_ProjectionMatrixInverse"),
		Map.entry("normalMatrix", "rs_NormalMatrix"),
		Map.entry("textureMatrix", "rs_TextureMatrix0"),
		Map.entry("chunkOffset", "rs_ChunkOffset"),
		Map.entry("entityColor", "rs_EntityColor"),
		Map.entry("entityId", "rs_EntityId"),
		Map.entry("blockEntityId", "rs_BlockEntityId"),
		Map.entry("currentRenderedItemId", "rs_ItemId"),
		Map.entry("alphaTestRef", "rs_AlphaTestRef"),
		Map.entry("renderStage", "rs_RenderStage"),
		Map.entry("instanceId", "rs_InstanceId")
	);

	/** Vertex attributes packs may declare, mapped to the adapter-provided global. */
	private static final Map<String, String> ATTRIBUTES = Map.ofEntries(
		Map.entry("mc_Entity", "rs_mc_Entity"),
		Map.entry("mc_midTexCoord", "rs_mc_midTexCoord"),
		Map.entry("at_tangent", "rs_at_tangent"),
		Map.entry("at_midBlock", "rs_at_midBlock"),
		Map.entry("at_velocity", "rs_at_velocity"),
		Map.entry("mc_chunkFade", "rs_mc_chunkFade"),
		Map.entry("vaPosition", "rs_Vertex"),
		Map.entry("vaColor", "rs_Color"),
		Map.entry("vaUV0", "rs_MultiTexCoord0"),
		Map.entry("vaUV1", "rs_OverlayUV"),
		Map.entry("vaUV2", "rs_MultiTexCoord1"),
		Map.entry("vaNormal", "rs_vaNormal")
	);

	/**
	 * Names Iris makes available even to shaders that never declare them; packs written against
	 * Iris rely on this. Value is the GLSL type.
	 */
	private static final Map<String, String> IMPLICIT = Map.ofEntries(
		Map.entry("modelViewMatrix", "mat4"),
		Map.entry("modelViewMatrixInverse", "mat4"),
		Map.entry("projectionMatrix", "mat4"),
		Map.entry("projectionMatrixInverse", "mat4"),
		Map.entry("normalMatrix", "mat3"),
		Map.entry("textureMatrix", "mat4"),
		Map.entry("vaPosition", "vec3"),
		Map.entry("vaColor", "vec4"),
		Map.entry("vaUV0", "vec2"),
		Map.entry("vaUV1", "ivec2"),
		Map.entry("vaUV2", "ivec2"),
		Map.entry("vaNormal", "vec3"),
		// How far a newly built chunk has faded in; packs read it without declaring it.
		Map.entry("mc_chunkFade", "float")
	);

	private final Options options;
	private final UniformBlock frame = BuiltinUniforms.BLOCK;

	private ShaderTranslator(Options options) {
		this.options = options;
	}

	public static Result translate(String vertexSource, String fragmentSource, Options options) {
		return new ShaderTranslator(options).run(vertexSource, fragmentSource);
	}

	private Result run(String vertexSource, String fragmentSource) {
		StageState vs = this.analyse(Stage.VERTEX, vertexSource);
		StageState fs = this.analyse(Stage.FRAGMENT, fragmentSource);

		if (!vs.hasMain) throw new TranslateException(this.options.name + ": vertex shader has no main()");
		if (!fs.hasMain) throw new TranslateException(this.options.name + ": fragment shader has no main()");

		VertexAdapter adapter = this.options.adapter;

		// Fixed-function varyings (gl_FrontColor -> gl_Color, gl_TexCoord[n], gl_FogFragCoord).
		Set<Integer> texCoords = new LinkedHashSet<>(vs.texCoordIndices);
		texCoords.addAll(fs.texCoordIndices);
		for (StageState st : new StageState[]{vs, fs}) {
			if (vs.used.contains("rs_FrontColor") || fs.used.contains("rs_FrontColor")) addVarying(st, "vec4", "rs_FrontColor");
			if (vs.used.contains("rs_FogFragCoord") || fs.used.contains("rs_FogFragCoord")) addVarying(st, "float", "rs_FogFragCoord");
			for (int index : texCoords) addVarying(st, "vec4", "rs_TexCoord" + index);
		}

		for (VertexAdapter.ExtraVarying ev : adapter.extraVaryings(vs.used, fs.used)) {
			for (StageState st : new StageState[]{vs, fs}) {
				Varying v = new Varying();
				v.name = ev.name();
				v.type = ev.type();
				v.flat = ev.flat();
				st.varyings.putIfAbsent(v.name, v);
			}
		}

		expandStructVaryings(vs);
		expandStructVaryings(fs);

		// Link varyings: fragment inputs must have a vertex output at the same location.
		List<String> zeroInit = new ArrayList<>();
		for (Varying fv : fs.varyings.values()) {
			Varying vv = vs.varyings.get(fv.name);
			if (vv == null) {
				vv = new Varying();
				vv.name = fv.name;
				vv.type = fv.type;
				vv.arraySize = fv.arraySize;
				vs.varyings.put(vv.name, vv);
				if (fv.arraySize == 0) zeroInit.add(fv.name + " = " + zeroValue(fv.type) + ";");
			}
		}

		int location = 0;
		for (Varying vv : vs.varyings.values()) {
			Varying fv = fs.varyings.get(vv.name);
			boolean flat = vv.flat || vv.needsFlat() || (fv != null && (fv.flat || fv.needsFlat()));
			vv.flat = flat;
			vv.location = location;
			if (fv != null) {
				fv.flat = flat;
				fv.location = location;
				fv.noperspective = vv.noperspective = fv.noperspective || vv.noperspective;
			}
			location += vv.slots();
		}

		Result result = new Result();
		result.vertex = this.emit(vs, zeroInit, result);
		result.fragment = this.emit(fs, List.of(), result);
		result.usesFrameBlock = vs.usesFrame || fs.usesFrame;
		result.usesCustomBlock = vs.usesCustom || fs.usesCustom;
		result.writesDepth = fs.writesDepth;
		return result;
	}

	/**
	 * The renderer takes no structs between the stages, so a varying of a struct type becomes an
	 * ordinary variable of that type, and each of its members a varying of its own.
	 */
	private static void expandStructVaryings(StageState st) {
		for (Varying v : new ArrayList<>(st.varyings.values())) {
			List<Member> members = st.structs.get(v.type);
			if (members == null) continue;
			if (v.arraySize > 0) throw new TranslateException("an array of structs cannot be passed between the stages: " + v.name);

			st.varyings.remove(v.name);
			st.structVaryings.put(v.name, v.type);
			expandMembers(st, v, members, "rs_sv_" + v.name, v.name, 0);
		}
	}

	private static void expandMembers(StageState st, Varying of, List<Member> members, String prefix, String path, int depth) {
		for (Member m : members) {
			List<Member> nested = st.structs.get(m.type());
			if (nested != null) {
				if (m.arraySize() > 0 || depth > 8) throw new TranslateException("too involved a struct to pass between the stages: " + of.name);
				expandMembers(st, of, nested, prefix + "_" + m.name(), path + "." + m.name(), depth + 1);
				continue;
			}

			Varying leaf = new Varying();
			leaf.name = prefix + "_" + m.name();
			leaf.type = m.type();
			leaf.arraySize = m.arraySize();
			leaf.flat = of.flat;
			leaf.noperspective = of.noperspective;
			leaf.centroid = of.centroid;
			st.varyings.put(leaf.name, leaf);

			String member = path + "." + m.name();
			st.structCopies.add(st.stage == Stage.VERTEX ? leaf.name + " = " + member + ";" : member + " = " + leaf.name + ";");
		}
	}

	private static void addVarying(StageState st, String type, String name) {
		Varying v = new Varying();
		v.name = name;
		v.type = type;
		st.varyings.putIfAbsent(name, v);
	}

	// ------------------------------------------------------------------------------------------
	// Analysis
	// ------------------------------------------------------------------------------------------

	private StageState analyse(Stage stage, String source) {
		StageState st = new StageState(stage);
		List<Tok> toks = GlslLexer.lex(source);

		for (Tok t : toks) {
			if (t.kind == Tok.Kind.DIRECTIVE && t.text.startsWith("#version")) {
				String[] parts = t.text.trim().split("\\s+");
				if (parts.length >= 2) {
					try {
						st.version = Integer.parseInt(parts[1]);
					} catch (NumberFormatException ignored) {
						// keep default
					}
				}
			}
		}

		this.renameTypes(st, toks);
		toks = emulateVolumes(st, toks);
		emulateLines(st, toks);
		st.items = GlobalParser.split(toks);
		separateComparingOverloads(st);
		renameRedefinedBuiltins(st.items, toks, st.version);

		for (GlobalParser.Item item : st.items) {
			if (item.kind == GlobalParser.Kind.DECLARATION && item.decl == null) analyseStruct(st, item);
		}

		for (GlobalParser.Item item : st.items) {
			switch (item.kind) {
				case DIRECTIVE -> {
					String text = item.toks.get(0).text;
					if (text.startsWith("#version") || text.startsWith("#extension") || text.startsWith("#line")) {
						item.removed = true;
					}
				}
				case FUNCTION -> {
					if ("main".equals(item.functionName)) {
						for (Tok t : item.toks) {
							if (t.isIdent() && t.is("main")) {
								t.text = "rs_pack_main";
								break;
							}
						}
						st.hasMain = true;
					}
				}
				case DECLARATION -> this.analyseDecl(st, item);
				default -> {
				}
			}
		}

		this.addImplicitGlobals(st);

		for (GlobalParser.Item item : st.items) {
			if (item.removed || item.kind == GlobalParser.Kind.SPACE || item.kind == GlobalParser.Kind.DIRECTIVE) continue;
			this.rewriteTokens(st, item.toks);
		}

		return st;
	}

	/** Declares Iris-provided names the shader uses without declaring them. */
	private void addImplicitGlobals(StageState st) {
		Set<String> declared = new HashSet<>();
		for (GlobalVar g : st.globals) declared.add(g.name);
		declared.addAll(st.varyings.keySet());
		declared.addAll(st.frameVisible);
		declared.addAll(st.customVisible);

		Set<String> referenced = new LinkedHashSet<>();
		for (GlobalParser.Item item : st.items) {
			if (item.kind == GlobalParser.Kind.FUNCTION) {
				if (item.functionName != null) declared.add(item.functionName);
			} else if (item.kind == GlobalParser.Kind.DECLARATION && item.decl != null && !item.removed) {
				for (Decl.Declarator dc : item.decl.declarators) declared.add(dc.name);
			}

			if (item.removed || item.kind == GlobalParser.Kind.SPACE || item.kind == GlobalParser.Kind.DIRECTIVE) continue;
			for (Tok t : item.toks) {
				if (t.isIdent() && IMPLICIT.containsKey(t.text)) referenced.add(t.text);
			}
		}

		boolean vertex = st.stage == Stage.VERTEX;
		for (String name : referenced) {
			if (declared.contains(name)) continue;
			String type = IMPLICIT.get(name);
			String source = DYNAMIC_UNIFORMS.get(name);
			if (source == null) {
				if (!vertex) continue;
				source = ATTRIBUTES.get(name);
			}
			if (source == null) continue;
			st.used.add(source);
			if (name.equals("vaPosition")) st.used.add("pack:vaPosition");
			GlobalVar g = new GlobalVar();
			g.type = type;
			g.name = name;
			g.runtimeInit = convert(type, source);
			st.globals.add(g);
		}
	}

	/** Renames types that do not exist in the target dialect and identifiers that became keywords. */
	private void renameTypes(StageState st, List<Tok> toks) {
		boolean legacy = st.version < 400;
		int n = toks.size();
		int braces = 0;
		int parens = 0;

		for (int i = 0; i < n; i++) {
			Tok t = toks.get(i);
			if (!t.isIdent()) {
				if (t.is("{")) braces++;
				else if (t.is("}")) braces--;
				else if (t.is("(")) parens++;
				else if (t.is(")")) parens--;
				continue;
			}

			if (t.is("sampler2DShadow")) {
				t.text = "sampler2D";
				Tok next = nextSolid(toks, i);
				if (braces == 0 && parens > 0) {
					// A parameter: the name means this within its function only.
					if (next != null && next.isIdent()) st.shadowParameters.add(next);
					continue;
				}
				if (next != null && next.isIdent()) st.shadowSamplers.add(next.text);
				// "uniform sampler2DShadow a, b;"
				int j = i + 1;
				while (j < n && !toks.get(j).is(";") && !toks.get(j).is(")") && !toks.get(j).is("{")) {
					if (toks.get(j).is(",")) {
						Tok after = nextSolid(toks, j);
						if (after != null && after.isIdent() && !after.is("sampler2D") && !isTypeName(after.text)) st.shadowSamplers.add(after.text);
					}
					j++;
				}
				continue;
			}

			if (ALWAYS_RENAMED.contains(t.text)) {
				t.text = "rs_id_" + t.text;
				continue;
			}

			if (legacy && NEW_KEYWORDS.contains(t.text)) {
				if (t.is("texture")) {
					// handled through sampler renaming / function mapping
					continue;
				}
				// Some of these are keywords from 1.30 on. Older packs use them as well, through
				// extensions their drivers accept without being asked, so there it depends on the use.
				if (st.version >= 130 ? KEYWORDS_130.contains(t.text) : usedAsKeyword(toks, i)) continue;
				t.text = "rs_id_" + t.text;
			}
		}
	}

	/** What the name a sampler of three dimensions is bound under begins with; the pack's name for it follows. */
	public static final String VOLUME_PREFIX = "rs_v3_";

	private static final Map<String, String> VOLUME_CALLS = Map.of(
		"texture", "rs_texture3D",
		"texture3D", "rs_texture3D",
		"textureLod", "rs_textureLod3D",
		"texture3DLod", "rs_textureLod3D",
		"textureGrad", "rs_textureGrad3D",
		"texelFetch", "rs_texelFetch3D",
		"texelFetch3D", "rs_texelFetch3D",
		"textureSize", "rs_textureSize3D"
	);

	/**
	 * The renderer has no textures of three dimensions. A sampler of one becomes a sampler of the
	 * atlas its slices are laid out in, and goes together with a description of that layout
	 * wherever it goes: as a second parameter of the pack's own functions, and into the functions
	 * that stand in for the built-in ones.
	 */
	private static List<Tok> emulateVolumes(StageState st, List<Tok> toks) {
		boolean any = false;
		for (Tok t : toks) {
			if (t.is("sampler3D")) {
				any = true;
				break;
			}
		}
		if (!any) return toks;
		st.used.add("rs_volume");

		List<Tok> out = new ArrayList<>(toks.size() + 64);
		Set<String> parameters = new HashSet<>(); // those of the function being read that are such samplers
		Set<String> hidden = new HashSet<>(); // its other parameters, which may share a uniform's name
		boolean declaring = false;
		int braces = 0;
		int parens = 0;
		int n = toks.size();

		for (int i = 0; i < n; i++) {
			Tok t = toks.get(i);
			if (!t.isIdent()) {
				if (t.is("{")) {
					braces++;
				} else if (t.is("}")) {
					if (--braces == 0) {
						parameters.clear();
						hidden.clear();
					}
				} else if (t.is("(")) {
					parens++;
				} else if (t.is(")")) {
					parens--;
				} else if (t.is(";") && braces == 0) {
					declaring = false;
					parameters.clear();
					hidden.clear();
				}
				out.add(t);
				continue;
			}

			if (t.is("sampler3D")) {
				t.text = "sampler2D";
				out.add(t);
				if (braces == 0 && parens > 0) {
					int j = i + 1;
					while (j < n && toks.get(j).isSpace()) j++;
					if (j < n && toks.get(j).isIdent()) {
						String name = toks.get(j).text;
						for (int k = i + 1; k <= j; k++) out.add(toks.get(k));
						out.add(new Tok(Tok.Kind.PUNCT, ","));
						out.add(new Tok(Tok.Kind.SPACE, " "));
						out.add(new Tok(Tok.Kind.IDENT, "rs_Volume"));
						out.add(new Tok(Tok.Kind.SPACE, " "));
						out.add(new Tok(Tok.Kind.IDENT, "rs_vol_" + name));
						parameters.add(name);
						hidden.remove(name);
						i = j;
					} else {
						// a prototype that leaves its parameters unnamed
						out.add(new Tok(Tok.Kind.PUNCT, ","));
						out.add(new Tok(Tok.Kind.SPACE, " "));
						out.add(new Tok(Tok.Kind.IDENT, "rs_Volume"));
					}
				} else if (braces == 0) {
					declaring = true;
				}
				continue;
			}

			out.add(t);

			if (braces == 0) {
				if (declaring) {
					st.volumeUniforms.add(t.text);
				} else if (parens > 0 && !parameters.contains(t.text)) {
					Tok next = nextSolid(toks, i);
					if (next != null && (next.is(",") || next.is(")"))) hidden.add(t.text);
				}
				continue;
			}

			if (!parameters.contains(t.text) && (hidden.contains(t.text) || !st.volumeUniforms.contains(t.text))) continue;
			int before = previousSolidIndex(toks, i);
			if (before < 0 || toks.get(before).is(".")) continue;

			out.add(new Tok(Tok.Kind.PUNCT, ","));
			out.add(new Tok(Tok.Kind.SPACE, " "));
			out.add(new Tok(Tok.Kind.IDENT, "rs_vol_" + t.text));

			// the built-in functions that read textures have stand-ins of their own
			if (toks.get(before).is("(")) {
				int callee = previousSolidIndex(toks, before);
				if (callee >= 0 && toks.get(callee).isIdent()) {
					String mapped = VOLUME_CALLS.get(toks.get(callee).text);
					if (mapped != null) toks.get(callee).text = mapped;
				}
			}
		}

		return out;
	}

	private static final Map<String, String> LINE_CALLS = Map.of(
		"texture", "rs_texture1D",
		"texture1D", "rs_texture1D",
		"textureLod", "rs_textureLod1D",
		"texture1DLod", "rs_textureLod1D",
		"textureGrad", "rs_textureGrad1D",
		"texelFetch", "rs_texelFetch1D",
		"texelFetch1D", "rs_texelFetch1D",
		"textureSize", "rs_textureSize1D"
	);

	/**
	 * The renderer has no textures of one dimension either. A sampler of one becomes a sampler of a
	 * texture one texel high, and the built-in functions that read it are given the missing coordinate.
	 */
	private static void emulateLines(StageState st, List<Tok> toks) {
		boolean any = false;
		for (Tok t : toks) {
			if (t.is("sampler1D")) {
				any = true;
				break;
			}
		}
		if (!any) return;
		st.used.add("rs_line");

		Set<String> uniforms = new HashSet<>();
		Set<String> parameters = new HashSet<>(); // those of the function being read that are such samplers
		Set<String> hidden = new HashSet<>(); // its other parameters, which may share a uniform's name
		boolean declaring = false;
		int braces = 0;
		int parens = 0;
		int n = toks.size();

		for (int i = 0; i < n; i++) {
			Tok t = toks.get(i);
			if (!t.isIdent()) {
				if (t.is("{")) {
					braces++;
				} else if (t.is("}")) {
					if (--braces == 0) {
						parameters.clear();
						hidden.clear();
					}
				} else if (t.is("(")) {
					parens++;
				} else if (t.is(")")) {
					parens--;
				} else if (t.is(";") && braces == 0) {
					declaring = false;
					parameters.clear();
					hidden.clear();
				}
				continue;
			}

			if (t.is("sampler1D")) {
				t.text = "sampler2D";
				if (braces == 0 && parens > 0) {
					Tok name = nextSolid(toks, i);
					if (name != null && name.isIdent()) {
						parameters.add(name.text);
						hidden.remove(name.text);
					}
				} else if (braces == 0) {
					declaring = true;
				}
				continue;
			}

			if (braces == 0) {
				if (declaring) {
					uniforms.add(t.text);
				} else if (parens > 0 && !parameters.contains(t.text)) {
					Tok next = nextSolid(toks, i);
					if (next != null && (next.is(",") || next.is(")"))) hidden.add(t.text);
				}
				continue;
			}

			if (!parameters.contains(t.text) && (hidden.contains(t.text) || !uniforms.contains(t.text))) continue;
			int before = previousSolidIndex(toks, i);
			if (before < 0 || !toks.get(before).is("(")) continue;
			int callee = previousSolidIndex(toks, before);
			if (callee >= 0 && toks.get(callee).isIdent()) {
				String mapped = LINE_CALLS.get(toks.get(callee).text);
				if (mapped != null) toks.get(callee).text = mapped;
			}
		}
	}

	private static int previousSolidIndex(List<Tok> toks, int i) {
		for (int j = i - 1; j >= 0; j--) {
			if (!toks.get(j).isSpace()) return j;
		}
		return -1;
	}

	/**
	 * Names a pack is free to use that mean something else here: keywords only Vulkan's GLSL has, and
	 * the names the generated code gives the game's own vertex inputs and uniforms.
	 */
	private static final Set<String> ALWAYS_RENAMED = Set.of(
		"sampler", "samplerShadow",
		"Position", "Color", "UV0", "UV1", "UV2", "Normal", "LineWidth", "Sampler0", "Sampler1", "Sampler2",
		"TerrainUniform", "ModelViewMat", "TextureSize", "Globals", "CameraBlockPos", "GlintAlpha", "CameraOffset", "GameTime",
		"ScreenSize", "MenuBlurRadius", "UseRgss", "ChunkSection", "ChunkPosition", "ChunkVisibility", "DynamicTransforms",
		"TextureMat", "ColorModulator", "ModelOffset", "Projection", "ProjMat", "PC", "a_Position", "a_Color", "a_TexCoord",
		"a_LightAndData", "u_Globals", "u_ProjectionMatrix", "u_ModelViewMatrix", "u_FogColor", "u_CameraOffset", "u_EnvironmentFog",
		"u_RenderFog", "u_TexelSize", "u_TexCoordShrink", "u_FadePeriodInv", "u_UseRGSS", "u_RegionOffset", "u_CurrentTime", "u_RegionID"
	);

	private static final Set<String> KEYWORDS_130 = Set.of("smooth", "flat", "noperspective", "centroid", "layout", "uint", "uvec2", "uvec3", "uvec4");
	private static final Set<String> AFTER_INTERPOLATION = Set.of("varying", "in", "out", "centroid", "smooth", "flat", "noperspective", "invariant");

	/** Whether a word that only later became a keyword is used as that keyword, not as a name. */
	private static boolean usedAsKeyword(List<Tok> toks, int i) {
		Tok next = nextSolid(toks, i);
		if (next == null) return false;

		return switch (toks.get(i).text) {
			case "smooth", "flat", "noperspective", "centroid" -> AFTER_INTERPOLATION.contains(next.text);
			case "layout" -> next.is("(");
			case "uint", "uvec2", "uvec3", "uvec4" -> next.is("(") || next.isIdent();
			default -> false;
		};
	}

	/** Notes the members of a struct the pack defines: "struct Name { members };". */
	private static void analyseStruct(StageState st, GlobalParser.Item item) {
		List<Tok> t = new ArrayList<>();
		for (Tok x : item.toks) {
			if (!x.isSpace() && !x.text.isEmpty()) t.add(x);
		}
		int i = 0;
		while (i < t.size() && !t.get(i).is("struct")) {
			if (!t.get(i).isIdent()) return;
			i++;
		}
		if (i + 2 >= t.size() || !t.get(i + 1).isIdent() || !t.get(i + 2).is("{")) return;

		List<Member> members = new ArrayList<>();
		String type = null;
		int arrayOfType = 0;
		boolean first = true;

		for (int k = i + 3; k < t.size() && !t.get(k).is("}"); k++) {
			Tok x = t.get(k);
			if (x.is(";")) {
				type = null;
				first = true;
				arrayOfType = 0;
				continue;
			}
			if (type == null) {
				// qualifiers come before the type
				if (!x.isIdent() || x.is("highp") || x.is("mediump") || x.is("lowp") || x.is("const")) continue;
				type = x.text;
				if (k + 2 < t.size() && t.get(k + 1).is("[")) arrayOfType = Math.max(1, parseIntOr(t.get(k + 2).text, 1));
				continue;
			}
			if (x.isIdent() && (first || t.get(k - 1).is(","))) {
				first = false;
				int count = arrayOfType;
				if (k + 2 < t.size() && t.get(k + 1).is("[")) count = Math.max(1, count) * Math.max(1, parseIntOr(t.get(k + 2).text, 1));
				members.add(new Member(type, x.text, count));
			}
		}

		st.structs.put(t.get(i + 1).text, members);
		item.structName = t.get(i + 1).text;
	}

	private static final Set<String> BUILTIN_1 = Set.of(
		"radians", "degrees", "sin", "cos", "tan", "asin", "acos", "atan", "sinh", "cosh", "tanh", "asinh", "acosh", "atanh", "exp", "log",
		"exp2", "log2", "sqrt", "inversesqrt", "floor", "trunc", "round", "roundEven", "ceil", "fract", "normalize", "length", "isnan",
		"isinf", "dFdx", "dFdy", "fwidth", "abs", "sign"
	);
	private static final Set<String> BUILTIN_2 = Set.of("pow", "atan", "mod", "min", "max", "step", "distance", "dot", "reflect");
	private static final Set<String> BUILTIN_3 = Set.of("clamp", "mix", "smoothstep", "fma", "faceforward");
	private static final Set<String> BUILTIN_INT = Set.of("abs", "sign", "min", "max", "clamp");
	private static final Set<String> BUILTIN_MATRIX = Set.of("transpose", "inverse", "determinant");
	private static final Set<String> FLOAT_TYPES = Set.of("float", "vec2", "vec3", "vec4");
	private static final Set<String> INT_TYPES = Set.of("int", "ivec2", "ivec3", "ivec4", "uint", "uvec2", "uvec3", "uvec4");

	/**
	 * A pack may define a function the language already has, with the very same parameters - to have
	 * it in an older GLSL version, or to change what it does. Their own one then stands for the name
	 * throughout; here it needs a name of its own for that.
	 */
	private static void renameRedefinedBuiltins(List<GlobalParser.Item> items, List<Tok> toks, int version) {
		Set<String> redefined = null;

		for (GlobalParser.Item item : items) {
			if (item.kind != GlobalParser.Kind.FUNCTION || item.functionName == null) continue;
			String name = item.functionName;

			// A function the language only got later, written out by a pack in an older version: no
			// other function goes by that name there. In a version that has it, a pack's own with as
			// many parameters replaces it.
			int[] later = LATER_BUILTINS.get(name);
			if (later != null && (version < later[0] || parameterCount(item.toks) == later[1])) {
				if (redefined == null) redefined = new HashSet<>();
				redefined.add(name);
				continue;
			}
			if (!BUILTIN_1.contains(name) && !BUILTIN_2.contains(name) && !BUILTIN_3.contains(name) && !BUILTIN_MATRIX.contains(name)
				&& !name.equals("cross") && !name.equals("refract")) {
				continue;
			}

			List<String> types = parameterTypes(item.toks);
			if (types != null && sameAsBuiltin(name, types)) {
				if (redefined == null) redefined = new HashSet<>();
				redefined.add(name);
			}
		}

		if (redefined == null) return;
		for (Tok t : toks) {
			if (t.isIdent() && redefined.contains(t.text)) t.text = "rs_fn_" + t.text;
		}
	}

	/** What the name of a function ends in that was written for a comparing sampler, next to one for a plain sampler. */
	private static final String COMPARED = "_rs_compared";

	/**
	 * Packs write a function once for a comparing sampler and once for a plain one. Here both are
	 * samplers of the same kind, so the function for comparing gets a name of its own - and so do,
	 * later on, the calls that hand it a comparing sampler.
	 */
	private static void separateComparingOverloads(StageState st) {
		if (st.shadowParameters.isEmpty()) return;

		Map<String, List<GlobalParser.Item>> byName = new HashMap<>();
		for (GlobalParser.Item item : st.items) {
			if (item.kind == GlobalParser.Kind.FUNCTION && item.functionName != null) {
				byName.computeIfAbsent(item.functionName, name -> new ArrayList<>()).add(item);
			}
		}

		for (Map.Entry<String, List<GlobalParser.Item>> group : byName.entrySet()) {
			if (group.getValue().size() < 2) continue;
			for (GlobalParser.Item compared : group.getValue()) {
				int parameter = comparingParameter(st, compared.toks);
				List<String> types = parameter < 0 ? null : parameterTypes(compared.toks);
				if (types == null) continue;

				for (GlobalParser.Item plain : group.getValue()) {
					if (plain == compared || comparingParameter(st, plain.toks) >= 0 || !types.equals(parameterTypes(plain.toks))) continue;
					for (int i = 0; i < compared.toks.size(); i++) {
						Tok t = compared.toks.get(i);
						if (!t.isIdent() || !t.is(group.getKey())) continue;
						t.text = group.getKey() + COMPARED;
						break;
					}
					compared.functionName = group.getKey() + COMPARED;
					st.comparingOverloads.put(group.getKey(), parameter);
					break;
				}
			}
		}
	}

	/** Which parameter of a function is a comparing sampler, or -1. */
	private static int comparingParameter(StageState st, List<Tok> function) {
		int i = 0;
		int n = function.size();
		while (i < n && !function.get(i).is("(")) i++;
		int index = 0;
		for (i++; i < n; i++) {
			Tok t = function.get(i);
			if (t.is(")")) break;
			if (t.is(",")) index++;
			else if (st.shadowParameters.contains(t)) return index;
		}
		return -1;
	}

	/** Functions that came into the language late: the version they came with, and how many parameters they take. */
	private static final Map<String, int[]> LATER_BUILTINS = Map.ofEntries(
		Map.entry("floatBitsToInt", new int[]{330, 1}), Map.entry("floatBitsToUint", new int[]{330, 1}),
		Map.entry("intBitsToFloat", new int[]{330, 1}), Map.entry("uintBitsToFloat", new int[]{330, 1}),
		Map.entry("packUnorm2x16", new int[]{400, 1}), Map.entry("unpackUnorm2x16", new int[]{400, 1}),
		Map.entry("packUnorm4x8", new int[]{400, 1}), Map.entry("unpackUnorm4x8", new int[]{400, 1}),
		Map.entry("packSnorm4x8", new int[]{400, 1}), Map.entry("unpackSnorm4x8", new int[]{400, 1}),
		Map.entry("packSnorm2x16", new int[]{420, 1}), Map.entry("unpackSnorm2x16", new int[]{420, 1}),
		Map.entry("packHalf2x16", new int[]{420, 1}), Map.entry("unpackHalf2x16", new int[]{420, 1}),
		Map.entry("bitCount", new int[]{400, 1}), Map.entry("findLSB", new int[]{400, 1}), Map.entry("findMSB", new int[]{400, 1}),
		Map.entry("bitfieldReverse", new int[]{400, 1}), Map.entry("bitfieldExtract", new int[]{400, 3}),
		Map.entry("bitfieldInsert", new int[]{400, 4}), Map.entry("ldexp", new int[]{400, 2}), Map.entry("frexp", new int[]{400, 2}),
		Map.entry("uaddCarry", new int[]{400, 3}), Map.entry("usubBorrow", new int[]{400, 3}),
		Map.entry("umulExtended", new int[]{400, 4}), Map.entry("imulExtended", new int[]{400, 4}),
		Map.entry("textureQueryLod", new int[]{400, 2}), Map.entry("textureQueryLevels", new int[]{430, 1}),
		Map.entry("dFdxFine", new int[]{450, 1}), Map.entry("dFdyFine", new int[]{450, 1}), Map.entry("fwidthFine", new int[]{450, 1}),
		Map.entry("dFdxCoarse", new int[]{450, 1}), Map.entry("dFdyCoarse", new int[]{450, 1}), Map.entry("fwidthCoarse", new int[]{450, 1})
	);

	/** How many parameters a function takes. */
	private static int parameterCount(List<Tok> function) {
		int i = 0;
		int n = function.size();
		while (i < n && !function.get(i).is("(")) i++;
		int depth = 0;
		int count = 0;
		boolean any = false;
		for (i++; i < n; i++) {
			Tok t = function.get(i);
			if (t.isSpace() || t.text.isEmpty()) continue;
			if (t.is("(") || t.is("[")) {
				depth++;
			} else if (t.is("]")) {
				depth--;
			} else if (t.is(")")) {
				if (depth-- == 0) return any ? count + 1 : 0;
			} else if (t.is(",") && depth == 0) {
				count++;
			} else if (!t.is("void")) {
				any = true;
			}
		}
		return -1;
	}

	/** The types of a function's parameters, or null when one of them is not a plain value. */
	private static List<String> parameterTypes(List<Tok> function) {
		List<String> types = new ArrayList<>();
		int i = 0;
		int n = function.size();
		while (i < n && !function.get(i).is("(")) i++;
		i++;

		String type = null;
		boolean any = false;
		for (; i < n; i++) {
			Tok t = function.get(i);
			if (t.isSpace() || t.text.isEmpty()) continue;
			if (t.is(")") || t.is(",")) {
				if (type != null) types.add(type);
				else if (any) return null;
				if (t.is(")")) return types;
				type = null;
				any = false;
				continue;
			}
			any = true;
			if (t.is("[") || t.is("out") || t.is("inout")) return null;
			if (!t.isIdent()) return null;
			if (t.is("in") || t.is("const") || t.is("highp") || t.is("mediump") || t.is("lowp")) continue;
			if (type == null) {
				if (t.is("void")) {
					any = false;
					continue;
				}
				type = t.text;
			}
		}
		return null;
	}

	private static boolean sameAsBuiltin(String name, List<String> types) {
		int n = types.size();
		if (n == 0) return false;
		String a = types.get(0);
		boolean same = true;
		for (String type : types) same &= type.equals(a);
		boolean floats = same && FLOAT_TYPES.contains(a);
		boolean ints = same && INT_TYPES.contains(a) && BUILTIN_INT.contains(name);

		return switch (n) {
			case 1 -> (BUILTIN_1.contains(name) && (floats || ints)) || (BUILTIN_MATRIX.contains(name) && a.startsWith("mat"));
			case 2 -> {
				String b = types.get(1);
				if (name.equals("cross")) yield a.equals("vec3") && b.equals("vec3");
				if (!BUILTIN_2.contains(name)) yield false;
				if (floats || ints) yield true;
				if (name.equals("step")) yield a.equals("float") && FLOAT_TYPES.contains(b);
				yield (name.equals("mod") || name.equals("min") || name.equals("max")) && FLOAT_TYPES.contains(a) && b.equals("float");
			}
			case 3 -> {
				String b = types.get(1);
				String c = types.get(2);
				if (name.equals("refract")) yield FLOAT_TYPES.contains(a) && b.equals(a) && c.equals("float");
				if (!BUILTIN_3.contains(name)) yield false;
				if (floats || ints) yield true;
				yield switch (name) {
					case "clamp" -> FLOAT_TYPES.contains(a) && b.equals("float") && c.equals("float");
					case "mix" -> FLOAT_TYPES.contains(a) && b.equals(a) && c.equals("float");
					case "smoothstep" -> a.equals("float") && b.equals("float") && FLOAT_TYPES.contains(c);
					default -> false;
				};
			}
			default -> false;
		};
	}

	private static final Set<String> STORAGE_QUALIFIERS = Set.of("uniform", "attribute", "varying", "in", "out", "inout", "const", "buffer");

	/**
	 * Splits "T a = x, b = y;" into the declaration "T a, b;" (written to {@code out}) and the
	 * assignments "a = x;" and "b = y;" (added to {@code deferred}). Returns false when the
	 * declaration has to stay as it is.
	 */
	private static boolean deferInitialisers(GlobalParser.Item item, StringBuilder out, List<String> deferred) {
		Decl d = GlobalParser.parseDecl(item.toks);
		if (d == null || d.declarators.isEmpty()) return false;
		for (String q : d.qualifiers) {
			if (STORAGE_QUALIFIERS.contains(q)) return false;
		}
		if (d.typeArray != null && d.typeArray.isEmpty()) return false;

		boolean any = false;
		for (Decl.Declarator dc : d.declarators) {
			if (dc.init == null) continue;
			// Unsized arrays take their size from the initialiser; brace lists cannot be assigned.
			if ((dc.arraySize != null && dc.arraySize.isEmpty()) || dc.init.startsWith("{")) return false;
			any = true;
		}
		if (!any) return false;

		for (String q : d.qualifiers) out.append(q).append(' ');
		out.append(d.type);
		if (d.typeArray != null) out.append('[').append(d.typeArray).append(']');
		out.append(' ');
		for (int i = 0; i < d.declarators.size(); i++) {
			Decl.Declarator dc = d.declarators.get(i);
			if (i > 0) out.append(", ");
			out.append(dc.name);
			if (dc.arraySize != null) out.append('[').append(dc.arraySize).append(']');
			if (dc.init != null) deferred.add(dc.name + " = " + dc.init + ";");
		}
		out.append(";");
		return true;
	}

	private static boolean isTypeName(String s) {
		return Std140.isBlockType(s) || s.startsWith("sampler") || s.startsWith("isampler") || s.startsWith("usampler");
	}

	private void analyseDecl(StageState st, GlobalParser.Item item) {
		Decl d = item.decl;
		if (d == null) return;

		// Markers left by the pack loader for comment directives.
		for (Decl.Declarator dc : d.declarators) {
			if (dc.name.startsWith("rs_db_") || dc.name.startsWith("rs_rt_") || dc.name.startsWith("rs_dir_")) {
				item.removed = true;
				return;
			}
		}

		if (d.has("uniform")) {
			item.removed = true;
			for (Decl.Declarator dc : d.declarators) this.analyseUniform(st, d, dc);
			return;
		}

		boolean vertex = st.stage == Stage.VERTEX;

		if (vertex && (d.has("attribute") || d.has("in"))) {
			item.removed = true;
			for (Decl.Declarator dc : d.declarators) {
				GlobalVar g = new GlobalVar();
				g.type = d.type;
				g.name = dc.name;
				g.arraySize = dc.arraySize;
				String source = ATTRIBUTES.get(dc.name);
				if (source != null && dc.arraySize == null) {
					st.used.add(source);
					if (dc.name.equals("vaPosition")) st.used.add("pack:vaPosition");
					g.runtimeInit = convert(d.type, source);
				} else if (dc.arraySize == null) {
					g.declInit = zeroValue(d.type);
				}
				st.globals.add(g);
			}
			return;
		}

		if (d.has("varying") || (vertex && d.has("out")) || (!vertex && d.has("in"))) {
			item.removed = true;
			for (Decl.Declarator dc : d.declarators) {
				Varying v = new Varying();
				v.name = dc.name;
				v.type = d.type;
				String arr = dc.arraySize != null ? dc.arraySize : d.typeArray;
				v.arraySize = arr == null ? 0 : parseIntOr(arr, 1);
				v.flat = d.has("flat");
				v.noperspective = d.has("noperspective");
				v.centroid = d.has("centroid");
				st.varyings.put(v.name, v);
			}
			return;
		}

		if (!vertex && d.has("out")) {
			item.removed = true;
			int explicit = d.layoutLocation();
			for (Decl.Declarator dc : d.declarators) {
				Output o = new Output();
				o.name = dc.name;
				o.type = d.type;
				o.index = explicit >= 0 ? explicit++ : st.outputs.size();
				st.outputs.add(o);
			}
		}
	}

	private void analyseUniform(StageState st, Decl d, Decl.Declarator dc) {
		String type = d.type;
		String name = dc.name;

		if (type.startsWith("sampler") || type.startsWith("isampler") || type.startsWith("usampler")) {
			// A sampler of three dimensions is bound under a name of its own: a pack may have one of two
			// dimensions by the same name elsewhere, and each reads a texture of its own kind.
			String binding = st.volumeUniforms.contains(name) ? VOLUME_PREFIX + name : this.resolveSampler(name);
			st.samplerDecls.put(binding, type);
			if (!binding.equals(name)) st.samplerRenames.put(name, binding);
			return;
		}

		if (type.startsWith("image") || type.startsWith("iimage") || type.startsWith("uimage")) {
			throw new TranslateException(this.options.name + ": image uniforms are not supported (" + name + ")");
		}

		boolean array = dc.arraySize != null || d.typeArray != null;

		String dynamic = DYNAMIC_UNIFORMS.get(name);
		if (dynamic != null && !array) {
			st.used.add(dynamic);
			GlobalVar g = new GlobalVar();
			g.type = type;
			g.name = name;
			g.runtimeInit = convert(type, dynamic);
			st.globals.add(g);
			return;
		}

		UniformBlock.Entry builtin = array ? null : this.frame.get(name);
		if (builtin != null) {
			st.usesFrame = true;
			if (builtin.type().equals(type)) {
				st.frameVisible.add(name);
			} else {
				GlobalVar g = new GlobalVar();
				g.type = type;
				g.name = name;
				g.runtimeInit = convert(type, this.frame.hiddenName(name));
				st.globals.add(g);
			}
			return;
		}

		UniformBlock custom = this.options.customUniforms;
		UniformBlock.Entry centry = custom == null || array ? null : custom.get(name);
		if (centry != null) {
			st.usesCustom = true;
			if (centry.type().equals(type)) {
				st.customVisible.add(name);
			} else {
				GlobalVar g = new GlobalVar();
				g.type = type;
				g.name = name;
				g.runtimeInit = convert(type, custom.hiddenName(name));
				st.globals.add(g);
			}
			return;
		}

		// Unknown uniform: behaves like an unset uniform (zero) unless it has a default value.
		GlobalVar g = new GlobalVar();
		g.type = type;
		g.name = name;
		g.arraySize = dc.arraySize != null ? dc.arraySize : d.typeArray;
		if (dc.init != null) {
			g.declInit = dc.init;
		} else if (g.arraySize == null) {
			g.declInit = zeroValue(type);
		}
		st.globals.add(g);
		st.used.add("unknown:" + name);
	}

	/** Maps a pack sampler name to the name it is bound under. */
	/**
	 * The first four colour buffers cannot be read while geometry is drawn into them. A sampler named
	 * after one is left unset there, which makes it read the first texture unit: the texture of what
	 * is being drawn. Packs do use the names that way.
	 */
	private static final Set<String> NOT_READ_BY_GEOMETRY = Set.of("colortex0", "colortex1", "colortex2", "colortex3");

	private String resolveSampler(String name) {
		String binding = this.bindingOf(name);
		if (this.options.hasHostTextures && NOT_READ_BY_GEOMETRY.contains(binding) && !this.options.ownTexture.test(binding)) {
			return this.options.adapter.albedoSampler();
		}
		return binding;
	}

	private String bindingOf(String name) {
		switch (name) {
			case "texture", "gtexture", "tex" -> {
				// Where nothing of the world is drawn, the first texture is the first colour buffer.
				return this.options.hasHostTextures ? this.options.adapter.albedoSampler() : "colortex0";
			}
			case "lightmap" -> {
				return this.options.hasHostTextures ? this.options.adapter.lightmapSampler() : "rs_white";
			}
			case "normals" -> {
				return "rs_normals";
			}
			case "specular" -> {
				return "rs_specular";
			}
			case "gcolor" -> {
				return "colortex0";
			}
			case "gdepth" -> {
				return "colortex1";
			}
			case "gnormal" -> {
				return "colortex2";
			}
			case "composite" -> {
				return "colortex3";
			}
			case "gaux1" -> {
				return "colortex4";
			}
			case "gaux2" -> {
				return "colortex5";
			}
			case "gaux3" -> {
				return "colortex6";
			}
			case "gaux4" -> {
				return "colortex7";
			}
			case "gdepthtex" -> {
				return "depthtex0";
			}
			case "watershadow" -> {
				return "shadowtex0";
			}
			case "shadow" -> {
				return this.options.shadowIsTex1 ? "shadowtex1" : "shadowtex0";
			}
			case "shadowcolor" -> {
				return "shadowcolor0";
			}
			default -> {
				return name;
			}
		}
	}

	// ------------------------------------------------------------------------------------------
	// Token rewriting
	// ------------------------------------------------------------------------------------------

	private void rewriteTokens(StageState st, List<Tok> toks) {
		boolean vertex = st.stage == Stage.VERTEX;
		int n = toks.size();
		// The function being read: its parameters that are comparing samplers, and its other
		// parameters, which may share the name of a comparing sampler declared outside.
		Set<String> comparing = new HashSet<>();
		Set<String> hidden = new HashSet<>();
		// Variables of the function that are called like one of the pack's samplers, with the depth of
		// the block each belongs to. One being declared only hides the sampler once its declaration is over.
		Map<String, Integer> locals = new HashMap<>();
		String declaring = null;
		int braces = 0;
		int parens = 0;

		for (int i = 0; i < n; i++) {
			Tok t = toks.get(i);
			if (!t.isIdent()) {
				if (t.is("{")) {
					braces++;
				} else if (t.is("}")) {
					if (--braces == 0) {
						comparing.clear();
						hidden.clear();
						locals.clear();
					} else if (!locals.isEmpty()) {
						int depth = braces;
						locals.values().removeIf(d -> d > depth);
					}
				} else if (t.is("(")) {
					parens++;
				} else if (t.is(")")) {
					parens--;
				} else if (t.is(";")) {
					if (braces == 0) {
						comparing.clear();
						hidden.clear();
					} else if (declaring != null) {
						locals.put(declaring, braces);
					}
					declaring = null;
				}
				continue;
			}

			Tok prev = prevSolid(toks, i);
			if (prev != null && prev.is(".")) continue; // field selection / swizzle

			String text = t.text;
			Tok next = nextSolid(toks, i);
			boolean call = next != null && next.is("(");

			if (braces == 0 && parens > 0 && next != null && (next.is(",") || next.is(")"))) {
				if (st.shadowParameters.contains(t)) {
					comparing.add(text);
					hidden.remove(text);
				} else if (!comparing.contains(text) && prev != null && prev.isIdent() && !NOT_A_TYPE.contains(prev.text)) {
					// a name behind a type; what a global variable is worked out from stands in brackets as well
					hidden.add(text);
				}
			}

			boolean declared = false;
			if (braces > 0 && next != null && prev != null && prev.isIdent() && !NOT_A_TYPE.contains(prev.text)
				&& (st.samplerRenames.containsKey(text) || st.shadowSamplers.contains(text))) {
				if (next.is("=")) {
					declaring = text;
					declared = true;
				} else if (next.is(";") || next.is(",") || next.is("[")) {
					locals.put(text, braces);
				}
			}

			if (call) {
				String mapped = TEXTURE_FUNCTIONS.get(text);
				if (mapped != null) {
					t.text = mapped;
					text = mapped;
					if (mapped.startsWith("rs_shadow")) st.used.add("rs_shadow");
				}

				Integer compared = st.comparingOverloads.get(text);
				if (compared != null) {
					Tok arg = argument(toks, i, compared);
					if (arg != null && (comparing.contains(arg.text) || (st.shadowSamplers.contains(arg.text) && !hidden.contains(arg.text) && !locals.containsKey(arg.text)))) {
						t.text = text + COMPARED;
					}
				}

				String shadowCall = SHADOW_CALLS.get(text);
				if (shadowCall != null) {
					Tok arg = firstArgument(toks, i);
					if (arg != null && (comparing.contains(arg.text) || (st.shadowSamplers.contains(arg.text) && !hidden.contains(arg.text) && !locals.containsKey(arg.text)))) {
						t.text = shadowCall;
						st.used.add("rs_shadow");
					}
				}

				// A texel offset has to be a constant; where a pack computes one, the coordinate is moved instead.
				Integer offsetAt = OFFSET_ARGUMENTS.get(t.text);
				if (offsetAt != null && computed(toks, i, offsetAt)) {
					t.text = "rs_" + t.text;
					st.used.add("rs_offset");
				}

				if (vertex && text.equals("ftransform")) {
					t.text = "rs_ftransform";
					st.used.add("rs_ftransform");
					st.used.add("rs_ModelViewMatrix");
					st.used.add("rs_ProjectionMatrix");
					st.used.add("rs_Vertex");
				}

				continue;
			}

			String sampler = st.samplerRenames.get(text);
			if (sampler != null) {
				// A parameter or a variable of the same name is not the sampler, and keeps the name it has:
				// under the sampler's new one it could get in the way of another sampler bound to the same texture.
				if (!declared && !hidden.contains(text) && !locals.containsKey(text)) t.text = sampler;
				continue;
			}

			if (text.startsWith("gl_")) {
				if (text.equals("gl_TextureMatrix") || text.equals("gl_TexCoord") || text.equals("gl_FragData")) {
					int index = this.consumeIndex(toks, i);
					if (index < 0) {
						throw new TranslateException(this.options.name + ": " + text + " must be indexed with a constant");
					}

					switch (text) {
						case "gl_TextureMatrix" -> {
							t.text = "rs_TextureMatrix" + Math.min(index, 2);
							st.used.add(t.text);
						}
						case "gl_TexCoord" -> {
							t.text = "rs_TexCoord" + index;
							st.texCoordIndices.add(index);
						}
						default -> {
							if (vertex) throw new TranslateException(this.options.name + ": gl_FragData used in a vertex shader");
							t.text = "rs_FragData" + index;
							st.fragDataIndices.add(index);
						}
					}
					continue;
				}

				String common = COMMON_BUILTINS.get(text);
				if (common != null) {
					t.text = common;
					st.used.add(common);
					if (common.equals("rs_ModelViewProjectionMatrix")) {
						st.used.add("rs_ModelViewMatrix");
						st.used.add("rs_ProjectionMatrix");
					}
					continue;
				}

				String mapped = (vertex ? VERTEX_BUILTINS : FRAGMENT_BUILTINS).get(text);
				if (mapped != null) {
					t.text = mapped;
					st.used.add(mapped);
					if (mapped.equals("rs_FragData0")) st.fragDataIndices.add(0);
					if (mapped.equals("rs_FragDepth")) st.writesDepth = true;
				}
			}
		}
	}

	/** Consumes "[ <int> ]" after token i, blanking those tokens, and returns the index (or -1). */
	private int consumeIndex(List<Tok> toks, int i) {
		int n = toks.size();
		int j = i + 1;
		while (j < n && toks.get(j).isSpace()) j++;
		if (j >= n || !toks.get(j).is("[")) return -1;
		int open = j;
		j++;
		while (j < n && toks.get(j).isSpace()) j++;
		if (j >= n || toks.get(j).kind != Tok.Kind.NUMBER) return -1;
		int value;
		try {
			value = Integer.parseInt(toks.get(j).text);
		} catch (NumberFormatException e) {
			return -1;
		}
		int num = j;
		j++;
		while (j < n && toks.get(j).isSpace()) j++;
		if (j >= n || !toks.get(j).is("]")) return -1;
		toks.get(open).text = "";
		toks.get(num).text = "";
		toks.get(j).text = "";
		return value;
	}

	private static Tok nextSolid(List<Tok> toks, int i) {
		for (int j = i + 1; j < toks.size(); j++) {
			Tok t = toks.get(j);
			if (!t.isSpace() && !t.text.isEmpty()) return t;
		}
		return null;
	}

	private static Tok prevSolid(List<Tok> toks, int i) {
		for (int j = i - 1; j >= 0; j--) {
			Tok t = toks.get(j);
			if (!t.isSpace() && !t.text.isEmpty()) return t;
		}
		return null;
	}

	/** Returns the first argument of the call at token i when it is a lone identifier. */
	private static Tok firstArgument(List<Tok> toks, int i) {
		return argument(toks, i, 0);
	}

	/** Says whether one of the arguments of the call at token i names anything but numbers and the types built from them. */
	private static boolean computed(List<Tok> toks, int i, int index) {
		int n = toks.size();
		int j = i + 1;
		while (j < n && !toks.get(j).is("(")) j++;
		j++;
		for (int depth = 0; j < n; j++) {
			Tok t = toks.get(j);
			if (t.is("(") || t.is("[")) {
				depth++;
			} else if (t.is(")") || t.is("]")) {
				if (depth-- == 0) return false;
			} else if (t.is(",") && depth == 0) {
				if (index-- == 0) return false;
			} else if (index == 0 && t.isIdent() && !OFFSET_CONSTRUCTORS.contains(t.text)) {
				return true;
			}
		}
		return false;
	}

	/** Returns one of the arguments of the call at token i when it is a lone identifier. */
	private static Tok argument(List<Tok> toks, int i, int index) {
		int n = toks.size();
		int j = i + 1;
		while (j < n && !toks.get(j).is("(")) j++;
		j++;
		for (int depth = 0; index > 0 && j < n; j++) {
			Tok t = toks.get(j);
			if (t.is("(") || t.is("[")) {
				depth++;
			} else if (t.is(")") || t.is("]")) {
				if (depth-- == 0) return null;
			} else if (t.is(",") && depth == 0) {
				index--;
			}
		}
		while (j < n && toks.get(j).isSpace()) j++;
		if (j >= n || !toks.get(j).isIdent()) return null;
		Tok arg = toks.get(j);
		j++;
		while (j < n && toks.get(j).isSpace()) j++;
		if (j < n && (toks.get(j).is(",") || toks.get(j).is(")"))) return arg;
		return null;
	}

	// ------------------------------------------------------------------------------------------
	// Emission
	// ------------------------------------------------------------------------------------------

	private String emit(StageState st, List<String> extraInit, Result result) {
		boolean vertex = st.stage == Stage.VERTEX;
		VertexAdapter adapter = this.options.adapter;
		StringBuilder sb = new StringBuilder(16384);

		sb.append("#version 450\n");
		sb.append("// ").append(this.options.name).append(vertex ? " (vertex)" : " (fragment)").append(", translated by ReShader\n");

		if (st.used.contains("rs_Fog")) {
			st.usesFrame = true;
		}

		// Adapter code may refer to members of the frame block, so it is generated before the block is declared.
		String adapterDecls = this.resolveFrameRefs(st, vertex ? adapter.vertexDecls(st.used) : adapter.fragmentDecls(st.used));
		String adapterInit = this.resolveFrameRefs(st, vertex ? adapter.vertexInit(st.used) : adapter.fragmentInit(st.used));

		if (st.usesFrame) sb.append(this.frame.emit(st.frameVisible));
		if (st.usesCustom) sb.append(this.options.customUniforms.emit(st.customVisible));

		sb.append(adapterDecls);
		sb.append('\n');

		if (adapter.readsAlbedo()) st.samplerDecls.putIfAbsent(adapter.albedoSampler(), "sampler2D");
		for (Map.Entry<String, String> s : st.samplerDecls.entrySet()) {
			sb.append("uniform ").append(s.getValue()).append(' ').append(s.getKey()).append(";\n");
			result.samplers.putIfAbsent(s.getKey(), s.getValue());
		}

		if (st.used.contains("rs_line")) sb.append(LINE_FUNCTIONS);
		if (st.used.contains("rs_volume")) {
			sb.append(VOLUME_FUNCTIONS);
			for (String name : st.volumeUniforms) {
				Volume v = this.options.volume.apply(name);
				if (v == null) v = Volume.NONE;
				sb.append("const rs_Volume rs_vol_").append(name).append(" = rs_Volume(ivec3(").append(v.width()).append(", ").append(v.height())
					.append(", ").append(v.depth()).append("), ").append(v.columns()).append(", ").append((v.clamp() ? 1 : 0) | (v.blur() ? 2 : 0)).append(");\n");
				result.volumeSamplers.add(VOLUME_PREFIX + name);
			}
		}

		if (vertex) {
			if (st.used.contains("rs_ftransform")) {
				sb.append("vec4 rs_ftransform() { return rs_ProjectionMatrix * (rs_ModelViewMatrix * rs_Vertex); }\n");
			}
			if (st.used.contains("rs_ClipVertex")) sb.append("vec4 rs_ClipVertex;\n");
			if (st.used.contains("rs_BackColor")) sb.append("vec4 rs_BackColor;\n");
			if (st.used.contains("rs_FrontSecondaryColor")) sb.append("vec4 rs_FrontSecondaryColor;\n");
			if (st.used.contains("rs_BackSecondaryColor")) sb.append("vec4 rs_BackSecondaryColor;\n");
		} else {
			if (st.used.contains("rs_FragCoord")) sb.append("vec4 rs_FragCoord;\n");
			if (st.used.contains("rs_FragDepth")) sb.append("float rs_FragDepth;\n");
			if (st.used.contains("rs_FrontSecondaryColor")) sb.append("const vec4 rs_FrontSecondaryColor = vec4(0.0);\n");
		}

		if (st.used.contains("rs_Fog")) {
			sb.append("struct rs_FogParameters { vec4 color; float density; float start; float end; float scale; };\n");
			sb.append("rs_FogParameters rs_Fog;\n");
		}

		if (st.used.contains("rs_shadow")) sb.append(SHADOW_FUNCTIONS);
		if (st.used.contains("rs_offset")) sb.append(OFFSET_FUNCTIONS);

		// Varyings are emitted in location order so both stages agree.
		for (Varying v : st.varyings.values()) emitVarying(sb, v, vertex);

		sb.append(vertex ? adapter.vertexFunctions() : adapter.fragmentFunctions());
		if (!vertex) this.emitOutputs(st, sb, result);

		for (GlobalVar g : st.globals) {
			sb.append(g.type).append(' ').append(g.name);
			if (g.arraySize != null) sb.append('[').append(g.arraySize).append(']');
			if (g.declInit != null) sb.append(" = ").append(g.declInit);
			sb.append(";\n");
		}

		sb.append('\n');

		// Initialisers of the pack's global variables may read values that only exist once the wrapper
		// main has set them up (gl_FragCoord, attributes, converted uniforms), so they run from there.
		List<String> deferred = new ArrayList<>();
		for (GlobalParser.Item item : st.items) {
			if (item.removed) continue;
			if (item.kind == GlobalParser.Kind.DECLARATION && item.decl != null && deferInitialisers(item, sb, deferred)) continue;
			int itemAt = sb.length();
			for (Tok t : item.toks) sb.append(t.text);
			if (!vertex && adapter.albedoRead() != null) {
				String text = sb.substring(itemAt);
				sb.setLength(itemAt);
				sb.append(replaceReads(text, adapter.albedoSampler(), adapter.albedoRead()));
			}
			if (item.structName != null) {
				// what the pack declared as varyings of this type
				for (Map.Entry<String, String> e : st.structVaryings.entrySet()) {
					if (e.getValue().equals(item.structName)) sb.append('\n').append(e.getValue()).append(' ').append(e.getKey()).append(';');
				}
			}
		}

		sb.append("\n\nvoid rs_init_globals() {\n");
		for (String line : deferred) sb.append('\t').append(line).append('\n');
		sb.append("}\n");

		sb.append("\nvoid main() {\n");

		if (st.used.contains("rs_Fog")) {
			sb.append("\trs_Fog = rs_FogParameters(vec4(").append(this.frameRef(st, "fogColor")).append(", 1.0), ")
				.append(this.frameRef(st, "fogDensity")).append(", ").append(this.frameRef(st, "fogStart")).append(", ")
				.append(this.frameRef(st, "fogEnd")).append(", 1.0 / max(").append(this.frameRef(st, "fogEnd")).append(" - ")
				.append(this.frameRef(st, "fogStart")).append(", 0.0001));\n");
		}

		boolean glDepth = this.options.shadowPass;
		if (vertex) {
			sb.append(adapterInit);
		} else {
			if (st.used.contains("rs_FragCoord")) {
				sb.append(glDepth ? "\trs_FragCoord = gl_FragCoord;\n" : "\trs_FragCoord = vec4(gl_FragCoord.xy, 1.0 - gl_FragCoord.z, gl_FragCoord.w);\n");
			}
			if (st.used.contains("rs_FragDepth")) sb.append(glDepth ? "\trs_FragDepth = gl_FragCoord.z;\n" : "\trs_FragDepth = 1.0 - gl_FragCoord.z;\n");
			sb.append(adapterInit);
		}

		for (GlobalVar g : st.globals) {
			if (g.runtimeInit != null) sb.append('\t').append(g.name).append(" = ").append(g.runtimeInit).append(";\n");
		}

		for (String line : extraInit) sb.append('\t').append(line).append('\n');
		if (!vertex) {
			for (String line : st.structCopies) sb.append('\t').append(line).append('\n');
		}

		if (vertex) {
			if (st.varyings.containsKey("rs_FrontColor")) sb.append("\trs_FrontColor = vec4(1.0);\n");

			if (adapter.runsMainTwice(st.used)) {
				sb.append("\trs_init_globals();\n\trs_pack_main();\n");
				sb.append(adapter.vertexBetween(st.used));
				sb.append("\trs_init_globals();\n\trs_pack_main();\n");
			} else {
				sb.append("\trs_init_globals();\n\trs_pack_main();\n");
			}

			for (String line : st.structCopies) sb.append('\t').append(line).append('\n');
			sb.append(this.resolveFrameRefs(st, adapter.vertexPost(st.used)));
			if (glDepth) {
				sb.append('\t').append(ClipSpace.shadowFromGlGlsl()).append('\n');
			} else {
				sb.append('\t').append(ClipSpace.fromGlGlsl()).append('\n');
			}
		} else {
			sb.append("\trs_init_globals();\n\trs_pack_main();\n");
			sb.append(adapter.fragmentPost(st.used));
			if (!Float.isNaN(this.options.alphaTest) && this.hasAlphaOutput(st, 0)) {
				sb.append("\tif (").append(this.outputName(st, 0)).append(".a < ").append(floatLiteral(this.options.alphaTest)).append(") discard;\n");
			}
			if (st.used.contains("rs_FragDepth")) sb.append(glDepth ? "\tgl_FragDepth = rs_FragDepth;\n" : "\tgl_FragDepth = 1.0 - rs_FragDepth;\n");
		}

		sb.append("}\n");

		for (String u : st.used) {
			if (u.startsWith("unknown:")) result.unknownUniforms.add(u.substring(8));
		}

		return sb.toString();
	}

	/** Puts something else in the place of every filtered read of a sampler. */
	static String replaceReads(String text, String sampler, String read) {
		Matcher m = Pattern.compile("\\b(texture|textureLod|textureGrad)\\s*\\(\\s*" + sampler + "\\s*,").matcher(text);
		StringBuilder out = new StringBuilder();
		int from = 0;
		while (m.find(from)) {
			int depth = 1, at = m.end();
			while (depth > 0) {
				char c = text.charAt(at++);
				if (c == '(') depth++;
				if (c == ')') depth--;
			}
			out.append(text, from, m.start()).append(read);
			from = at;
		}
		return out.append(text, from, text.length()).toString();
	}

	private static void emitVarying(StringBuilder sb, Varying v, boolean vertex) {
		sb.append("layout(location = ").append(v.location).append(") ");
		if (v.flat) sb.append("flat ");
		else if (v.noperspective) sb.append("noperspective ");
		sb.append(vertex ? "out " : "in ").append(v.type).append(' ').append(v.name);
		if (v.arraySize > 0) sb.append('[').append(v.arraySize).append(']');
		sb.append(";\n");
	}

	private String frameRef(StageState st, String name) {
		return st.frameVisible.contains(name) ? name : this.frame.hiddenName(name);
	}

	private static final Pattern FRAME_REF = Pattern.compile("\\$\\{frame:(\\w+)}");

	/** Replaces <code>${frame:name}</code> in adapter code by the name that frame block member has in this stage. */
	private String resolveFrameRefs(StageState st, String text) {
		if (text.indexOf("${frame:") < 0) return text;
		Matcher m = FRAME_REF.matcher(text);
		StringBuilder sb = new StringBuilder(text.length() + 64);
		while (m.find()) {
			st.usesFrame = true;
			m.appendReplacement(sb, Matcher.quoteReplacement(this.frameRef(st, m.group(1))));
		}
		m.appendTail(sb);
		return sb.toString();
	}

	private boolean hasOutput(StageState st, int index) {
		if (st.fragDataIndices.contains(index)) return true;
		for (Output o : st.outputs) {
			if (o.index == index) return true;
		}
		return false;
	}

	/** Whether the output an alpha test would look at has an alpha to test. */
	private boolean hasAlphaOutput(StageState st, int index) {
		for (Output o : st.outputs) {
			if (o.index == index) return o.type.equals("vec4");
		}
		return st.fragDataIndices.contains(index);
	}

	private String outputName(StageState st, int index) {
		for (Output o : st.outputs) {
			if (o.index == index) return o.name;
		}
		return "rs_FragData" + index;
	}

	private void emitOutputs(StageState st, StringBuilder sb, Result result) {
		int[] drawBuffers = this.options.drawBuffers;

		for (int index : st.fragDataIndices) {
			int loc = index < drawBuffers.length ? this.options.attachmentLocation.applyAsInt(drawBuffers[index]) : -1;
			if (loc >= 0 && result.writtenLocations.add(loc)) {
				sb.append("layout(location = ").append(loc).append(") out vec4 rs_FragData").append(index).append(";\n");
			} else {
				sb.append("vec4 rs_FragData").append(index).append(";\n");
			}
		}

		for (Output o : st.outputs) {
			int loc = o.index < drawBuffers.length ? this.options.attachmentLocation.applyAsInt(drawBuffers[o.index]) : -1;
			if (loc >= 0 && result.writtenLocations.add(loc)) {
				sb.append("layout(location = ").append(loc).append(") out ").append(o.type).append(' ').append(o.name).append(";\n");
			} else {
				sb.append(o.type).append(' ').append(o.name).append(";\n");
			}
		}
	}

	// ------------------------------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------------------------------

	static String zeroValue(String type) {
		return switch (type) {
			case "float" -> "0.0";
			case "int" -> "0";
			case "uint" -> "0u";
			case "bool" -> "false";
			default -> type + "(0)";
		};
	}

	/** Builds an expression converting an adapter value (float vector or matrix) to the pack's declared type. */
	static String convert(String type, String source) {
		return type + "(" + source + ")";
	}

	private static int parseIntOr(String s, int fallback) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String floatLiteral(float f) {
		String s = Float.toString(f);
		return s.contains(".") || s.contains("E") ? s : s + ".0";
	}

	/** Reading a texture of one dimension from one a single texel high. */
	private static final String LINE_FUNCTIONS = """
		vec4 rs_texture1D(sampler2D s, float x) { return texture(s, vec2(x, 0.5)); }
		vec4 rs_texture1D(sampler2D s, float x, float bias) { return texture(s, vec2(x, 0.5)); }
		vec4 rs_textureLod1D(sampler2D s, float x, float lod) { return textureLod(s, vec2(x, 0.5), lod); }
		vec4 rs_textureGrad1D(sampler2D s, float x, float dx, float dy) { return textureGrad(s, vec2(x, 0.5), vec2(dx, 0.0), vec2(dy, 0.0)); }
		vec4 rs_texelFetch1D(sampler2D s, int x, int lod) { return texelFetch(s, ivec2(x, 0), lod); }
		int rs_textureSize1D(sampler2D s, int lod) { return textureSize(s, lod).x; }
		""";

	/**
	 * Reading a texture of three dimensions from the atlas of its slices. Each slice has a border of
	 * one texel that repeats it or extends its edge, so the graphics card can filter within a slice;
	 * between two slices the filtering is done here. Flags: 1 - clamped rather than repeated,
	 * 2 - filtered.
	 */
	private static final String VOLUME_FUNCTIONS = """
		struct rs_Volume { ivec3 size; int columns; int flags; };
		ivec2 rs_volumeSlice(rs_Volume v, int slice) {
			return ivec2(slice % v.columns, slice / v.columns) * (v.size.xy + 2) + 1;
		}
		vec4 rs_texelFetch3D(sampler2D s, rs_Volume v, ivec3 c, int lod) {
			return texelFetch(s, rs_volumeSlice(v, c.z) + c.xy, 0);
		}
		vec4 rs_texture3D(sampler2D s, rs_Volume v, vec3 p) {
			bool clamped = (v.flags & 1) != 0;
			vec3 q = (clamped ? clamp(p, 0.0, 1.0) : fract(p)) * vec3(v.size);
			if ((v.flags & 2) == 0) return rs_texelFetch3D(s, v, min(ivec3(q), v.size - 1), 0);
			float z = floor(q.z - 0.5);
			ivec2 slices = ivec2(z) + ivec2(0, 1);
			slices = clamped ? clamp(slices, 0, v.size.z - 1) : (slices + v.size.z) % v.size.z;
			vec2 scale = 1.0 / vec2(textureSize(s, 0));
			return mix(
				textureLod(s, (vec2(rs_volumeSlice(v, slices.x)) + q.xy) * scale, 0.0),
				textureLod(s, (vec2(rs_volumeSlice(v, slices.y)) + q.xy) * scale, 0.0),
				q.z - 0.5 - z);
		}
		vec4 rs_texture3D(sampler2D s, rs_Volume v, vec3 p, float bias) { return rs_texture3D(s, v, p); }
		vec4 rs_textureLod3D(sampler2D s, rs_Volume v, vec3 p, float lod) { return rs_texture3D(s, v, p); }
		vec4 rs_textureGrad3D(sampler2D s, rs_Volume v, vec3 p, vec3 dx, vec3 dy) { return rs_texture3D(s, v, p); }
		ivec3 rs_textureSize3D(sampler2D s, rs_Volume v, int lod) { return v.size; }
		""";

	private static final String OFFSET_FUNCTIONS = """
		vec4 rs_textureOffset(sampler2D s, vec2 p, ivec2 o) { return texture(s, p + vec2(o) / vec2(textureSize(s, 0))); }
		vec4 rs_textureOffset(sampler2D s, vec2 p, ivec2 o, float bias) { return texture(s, p + vec2(o) / vec2(textureSize(s, 0)), bias); }
		vec4 rs_textureLodOffset(sampler2D s, vec2 p, float lod, ivec2 o) { return textureLod(s, p + vec2(o) / vec2(textureSize(s, int(lod))), lod); }
		vec4 rs_texelFetchOffset(sampler2D s, ivec2 p, int lod, ivec2 o) { return texelFetch(s, p + o, lod); }
		""";

	private static final String SHADOW_FUNCTIONS = """
		float rs_shadowCompare(sampler2D s, vec3 c) {
			ivec2 size = textureSize(s, 0);
			vec2 p = c.xy * vec2(size) - 0.5;
			ivec2 base = ivec2(floor(p));
			vec2 f = p - vec2(base);
			ivec2 hi = size - 1;
			float d00 = texelFetch(s, clamp(base, ivec2(0), hi), 0).r;
			float d10 = texelFetch(s, clamp(base + ivec2(1, 0), ivec2(0), hi), 0).r;
			float d01 = texelFetch(s, clamp(base + ivec2(0, 1), ivec2(0), hi), 0).r;
			float d11 = texelFetch(s, clamp(base + ivec2(1, 1), ivec2(0), hi), 0).r;
			vec4 lit = step(vec4(c.z), vec4(d00, d10, d01, d11));
			return mix(mix(lit.x, lit.y, f.x), mix(lit.z, lit.w, f.x), f.y);
		}
		float rs_shadowTexture(sampler2D s, vec3 c) { return rs_shadowCompare(s, c); }
		float rs_shadowTexture(sampler2D s, vec3 c, float bias) { return rs_shadowCompare(s, c); }
		float rs_shadowTextureLod(sampler2D s, vec3 c, float lod) { return rs_shadowCompare(s, c); }
		float rs_shadowTextureGrad(sampler2D s, vec3 c, vec2 dx, vec2 dy) { return rs_shadowCompare(s, c); }
		float rs_shadowTextureOffset(sampler2D s, vec3 c, ivec2 o) { return rs_shadowCompare(s, vec3(c.xy + vec2(o) / vec2(textureSize(s, 0)), c.z)); }
		float rs_shadowTextureLodOffset(sampler2D s, vec3 c, float lod, ivec2 o) { return rs_shadowTextureOffset(s, c, o); }
		float rs_shadowTextureProj(sampler2D s, vec4 c) { return rs_shadowCompare(s, c.xyz / c.w); }
		vec4 rs_shadowTextureGather(sampler2D s, vec2 c, float z) { return step(vec4(z), textureGather(s, c)); }
		vec4 rs_shadow2D(sampler2D s, vec3 c) { return vec4(rs_shadowCompare(s, c)); }
		vec4 rs_shadow2DLod(sampler2D s, vec3 c, float lod) { return vec4(rs_shadowCompare(s, c)); }
		vec4 rs_shadow2DProj(sampler2D s, vec4 c) { return vec4(rs_shadowCompare(s, c.xyz / c.w)); }
		""";
}
