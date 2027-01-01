package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.BlendEquation;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PolygonMode;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.reshader.dev.Profile;
import dev.reshader.ReShader;
import dev.reshader.compat.ScoriaCompat;
import dev.reshader.glsl.ShaderTranslator;
import dev.reshader.glsl.adapter.FullscreenAdapter;
import dev.reshader.glsl.adapter.HostAdapter;
import dev.reshader.glsl.adapter.ScoriaAdapter;
import dev.reshader.glsl.adapter.SodiumAdapter;
import dev.reshader.mixin.RenderPipelineInvoker;
import dev.reshader.pack.PackDirectives;
import dev.reshader.pack.TextureDirective;
import dev.reshader.pack.ProgramSource;
import dev.reshader.pack.PropertiesFile;
import dev.reshader.pack.ShaderPack;
import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.TerrainFormat;
import dev.reshader.uniform.BuiltinUniforms;
import dev.reshader.uniform.CustomUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResult;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything needed to render one dimension with one shader pack: the pack's programs, its
 * render targets and the logic that derives pack-driven variants of the host's pipelines.
 */
public final class WorldPipeline implements AutoCloseable {
	/** A part of the frame; the key is the one a pack's textures are assigned to it under. */
	enum Stage {
		BEGIN("begin"),
		SHADOW("gbuffers"),
		SHADOWCOMP("shadowcomp"),
		PREPARE("prepare"),
		GBUFFERS("gbuffers"),
		DEFERRED("deferred"),
		COMPOSITE("composite");

		final String key;

		Stage(String key) {
			this.key = key;
		}
	}

	private static final int[] DEFAULT_DRAW_BUFFERS = {0, 1};
	private static final int MAX_ATTACHMENTS = 8;

	private static final String DEFAULT_GEOMETRY_VERTEX = """
		#version 120
		void main() {
			gl_Position = ftransform();
			gl_TexCoord[0] = gl_TextureMatrix[0] * gl_MultiTexCoord0;
			gl_FrontColor = gl_Color;
		}
		""";

	private static final String DEFAULT_FULLSCREEN_VERTEX = """
		#version 120
		void main() {
			gl_Position = ftransform();
			gl_TexCoord[0] = gl_MultiTexCoord0;
		}
		""";

	private static final String UTIL_VERTEX = """
		#version 450
		layout(location = 0) out vec2 rs_uv;
		void main() {
			vec2 uv = vec2(float((gl_VertexIndex << 1) & 2), float(gl_VertexIndex & 2));
			rs_uv = uv;
			gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
		}
		""";

	/** Shows a whole texture of any size; only used by the diagnostic views. */
	private static final String SCALED_BLIT_FRAGMENT = """
		#version 450
		uniform sampler2D rs_source;
		layout(location = 0) in vec2 rs_uv;
		layout(location = 0) out vec4 rs_out;
		void main() {
			rs_out = vec4(texture(rs_source, rs_uv).rgb, 1.0);
		}
		""";

	private static final String DEPTH_CONVERT_FRAGMENT = """
		#version 450
		uniform sampler2D rs_source;
		layout(location = 0) out float rs_out;
		void main() {
			rs_out = 1.0 - texelFetch(rs_source, ivec2(gl_FragCoord.xy), 0).r;
		}
		""";

	private static final String BLIT_FRAGMENT = """
		#version 450
		uniform sampler2D rs_source;
		layout(location = 0) out vec4 rs_out;
		void main() {
			rs_out = vec4(texelFetch(rs_source, ivec2(gl_FragCoord.xy), 0).rgb, 1.0);
		}
		""";

	/** Halves a mip level into the next one. */
	private static final String MIP_FRAGMENT = """
		#version 450
		uniform sampler2D rs_source;
		layout(location = 0) in vec2 rs_uv;
		layout(location = 0) out vec4 rs_out;
		void main() {
			rs_out = textureLod(rs_source, rs_uv, 0.0);
		}
		""";

	private static final String NULL_FRAGMENT = """
		#version 450
		void main() {
		}
		""";

	private static final String NULL_VERTEX = """
		#version 450
		void main() {
			gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
		}
		""";

	private static int nextGeneration = 1;
	private static int nextId;

	public final ShaderPack pack;
	public final String dimensionFolder;
	public final int generation = nextGeneration++;

	private final TargetSettings settings;
	private final PackDirectives directives;
	private final EnumMap<ProgramId, Optional<ProgramSource>> programs = new EnumMap<>(ProgramId.class);
	/** What geometry is drawn into, by {@link Phase}; the shadow pass has targets of its own and none here. */
	private final Layout[] layouts = new Layout[Phase.VALUES.length];
	private final boolean[] usedTargets = new boolean[TargetSettings.COUNT];
	private final boolean[] flippedTargets = new boolean[TargetSettings.COUNT];

	private final List<FullscreenPass> prepare = new ArrayList<>();
	/** Run first thing in a frame, before the shadow map is drawn. */
	private final List<FullscreenPass> begin = new ArrayList<>();
	/** Run on the shadow map once it is drawn; these draw to the shadow colour targets. */
	private final List<FullscreenPass> shadowcomp = new ArrayList<>();
	/** The shadow colour targets the shadowcomp programs draw to, one bit each: those need a second texture to draw into. */
	private int shadowAlternates;
	private final List<FullscreenPass> deferred = new ArrayList<>();
	private final List<FullscreenPass> composite = new ArrayList<>();
	private FullscreenPass finalPass;

	private final Map<String, String> customTexturePaths = new HashMap<>();
	private final Map<String, Integer> bindingBits = new LinkedHashMap<>();
	private final Set<String> warned = new HashSet<>();

	/**
	 * The colour targets attached while geometry is drawn, and where each sits among the attachments.
	 * A pass holds eight at most. A pack that draws geometry into more than that gets a set for each
	 * part of the frame - the sky, the world, the hand - with what the programs of that part write.
	 */
	private static final class Layout {
		/** colortex indices in attachment order: first the one that takes colour from shaders that are not the pack's. */
		final int[] targets;
		/** colortex index to attachment slot, or -1. */
		final int[] slot = new int[TargetSettings.COUNT];
		final Map<Long, Variant> nullVariants = new HashMap<>();

		Layout(TreeSet<Integer> attached, int first) {
			this.targets = new int[attached.size()];
			int count = 0;
			this.targets[count++] = first;
			for (int target : attached) {
				if (target != first) this.targets[count++] = target;
			}
			Arrays.fill(this.slot, -1);
			for (int i = 0; i < this.targets.length; i++) this.slot[this.targets[i]] = i;
		}
	}

	/** Shadow map configuration, or null when the pack has no shadow program. */
	private final ShadowSettings shadowSettings;
	/** shadowcolor indices attached during the shadow pass, ascending. */
	private final int[] shadowColorTargets;
	/** shadowcolor index to attachment slot during the shadow pass, or -1. */
	private final int[] shadowSlot = new int[ShadowSettings.COLOR_COUNT];
	private final Map<Long, Variant> shadowNullVariants = new HashMap<>();
	private ShadowTargets shadowTargets;
	private boolean shadowsRendered;

	public final FrameUniforms uniforms = new FrameUniforms();
	private CustomUniforms custom;
	private ByteBuffer customData;
	private GpuBuffer customBuffer;
	private final DefaultTextures textures = new DefaultTextures();
	private RenderTargets targets;
	/** Whether any program tells the depth of the hands from that of the world behind them (depthtex2). */
	private final boolean depthWithoutHands;
	/** Whether anything reads the depth of the solid world (depthtex1, and depthtex0 until the level is complete). */
	private boolean readsSolidDepth;
	private static final String CENTER_DEPTH = "centerDepthSmooth";
	/** Whether a fullscreen program or a uniform of the pack's own uses the depth in the middle of the screen. */
	private boolean readsCenterDepth;
	/** Reads that depth; null when nothing uses it. */
	private CenterDepth centerDepth;
	/** Whether anything reads the depth of the complete level (depthtex0 in the composite and final programs). */
	private boolean readsFullDepth;
	/** Whether the shadow map without what is see-through (shadowtex1) is kept apart from the complete one. */
	private boolean copiesShadowDepth;
	private CompiledRenderPipeline depthConvert;
	private CompiledRenderPipeline blit;
	private CompiledRenderPipeline scaledBlit;
	/** One pipeline per format of the targets that need mip levels. */
	private final Map<GpuFormat, CompiledRenderPipeline> mipPipelines = new HashMap<>();
	/** The targets the fullscreen pass being drawn reads with mip levels, one bit each. */
	private int mipSampled;
	/** The targets fullscreen passes have drawn to so far in this frame, one bit each. */
	private int passWritten;
	private int noiseResolution = 256;
	private GpuFormat outputFormat = GpuFormat.RGBA8_UNORM;

	public WorldPipeline(ShaderPack pack, String dimensionFolder, GpuFormat outputFormat) {
		this.pack = pack;
		this.dimensionFolder = dimensionFolder;
		this.outputFormat = outputFormat;
		this.directives = pack.directives();

		// Load every program up front: the const directives of all of them decide the target formats.
		Map<String, String> consts = new HashMap<>();
		TreeSet<Integer> attached = new TreeSet<>();
		attached.add(0);

		TreeSet<Integer> shadowAttached = new TreeSet<>();
		boolean hasShadow = false;

		for (ProgramId id : ProgramId.VALUES) {
			ProgramSource source = pack.program(dimensionFolder, id.fileName);
			this.programs.put(id, Optional.ofNullable(source));
			if (source == null) continue;
			this.collectConsts(source, consts);
			if (id.isShadow()) {
				hasShadow = true;
				for (int buffer : drawBuffers(source)) {
					if (buffer >= 0 && buffer < ShadowSettings.COLOR_COUNT) shadowAttached.add(buffer);
				}
				continue;
			}
			for (int buffer : drawBuffers(source)) {
				if (buffer >= 0 && buffer < TargetSettings.COUNT) attached.add(buffer);
			}
		}

		List<ProgramSource> beginSources = this.findFullscreen("begin");
		List<ProgramSource> shadowcompSources = hasShadow ? this.findFullscreen("shadowcomp") : List.of();
		for (ProgramSource s : beginSources) this.collectConsts(s, consts);
		for (ProgramSource s : shadowcompSources) {
			this.collectConsts(s, consts);
			for (int buffer : drawBuffers(s)) {
				if (buffer >= 0 && buffer < ShadowSettings.COLOR_COUNT) shadowAttached.add(buffer);
			}
		}
		List<ProgramSource> prepareSources = this.findFullscreen("prepare");
		List<ProgramSource> deferredSources = this.findFullscreen("deferred");
		List<ProgramSource> compositeSources = this.findFullscreen("composite");
		ProgramSource finalSource = pack.program(dimensionFolder, "final");
		for (ProgramSource s : prepareSources) this.collectConsts(s, consts);
		for (ProgramSource s : deferredSources) this.collectConsts(s, consts);
		for (ProgramSource s : compositeSources) this.collectConsts(s, consts);
		if (finalSource != null) this.collectConsts(finalSource, consts);

		List<ProgramSource> fullscreen = new ArrayList<>(deferredSources);
		fullscreen.addAll(compositeSources);
		if (finalSource != null) fullscreen.add(finalSource);
		for (Optional<ProgramSource> geometry : this.programs.values()) geometry.ifPresent(fullscreen::add);
		this.depthWithoutHands = fullscreen.stream().anyMatch(WorldPipeline::readsDepthWithoutHands);

		this.settings = new TargetSettings(consts);
		this.settings.applySizes(this.directives);
		this.applyConsts(consts);

		this.shadowSettings = hasShadow ? new ShadowSettings(consts) : null;
		this.uniforms.shadow = this.shadowSettings;
		if (hasShadow) this.shadowCulling = this.shadowCullingMode();
		if (shadowAttached.isEmpty()) shadowAttached.add(0);
		this.shadowColorTargets = shadowAttached.stream().mapToInt(Integer::intValue).toArray();
		Arrays.fill(this.shadowSlot, -1);
		for (int slot = 0; slot < this.shadowColorTargets.length; slot++) this.shadowSlot[this.shadowColorTargets[slot]] = slot;

		// Geometry is drawn at the size of the view; a target of another size cannot take part in that.
		attached.removeIf(target -> target != 0 && this.settings.size[target] != null);
		if (attached.size() <= MAX_ATTACHMENTS) {
			Arrays.fill(this.layouts, new Layout(attached, attached.first()));
		} else {
			// More than a pass can hold. No program writes to them all, though, and neither do those drawn together.
			Layout world = this.layoutOf(attached, id -> id != ProgramId.SKY_BASIC && id != ProgramId.SKY_TEXTURED && id != ProgramId.HAND && id != ProgramId.HAND_WATER);
			Arrays.fill(this.layouts, world);
			this.layouts[Phase.SKY.ordinal()] = this.layoutOf(attached, id -> id == ProgramId.SKY_BASIC || id == ProgramId.SKY_TEXTURED || id == ProgramId.BASIC || id == ProgramId.TEXTURED);
			Layout hands = this.layoutOf(attached, id -> id == ProgramId.HAND || id == ProgramId.HAND_WATER || id == ProgramId.ARMOR_GLINT || id == ProgramId.LINE);
			this.layouts[Phase.HAND.ordinal()] = hands;
			this.layouts[Phase.HAND_TRANSLUCENT.ordinal()] = hands;
		}
		this.layouts[Phase.SHADOW.ordinal()] = null;
		for (Layout layout : this.layouts) {
			if (layout == null) continue;
			for (int target : layout.targets) this.usedTargets[target] = true;
		}

		PropertiesFile properties = pack.shaderProperties();
		for (Map.Entry<String, String> e : properties.withPrefix("texture.").entrySet()) {
			// "<stage>.<sampler>", or "noise". Plain pixel data stands in only for samplers of as many dimensions as
			// it has, so a sampler name can have one texture of each kind; anything after the name tells their keys apart.
			String[] key = e.getKey().split("\\.");
			String value = e.getValue().trim();
			TextureDirective directive = TextureDirective.parse(value);
			if (key.length < 2) {
				this.customTexturePaths.put(key[0], value);
			} else if (directive != null && directive.raw()) {
				this.customTexturePaths.put(key[0] + "." + key[1] + "#" + directive.dimensions(), value);
			} else {
				this.customTexturePaths.put(key[0] + "." + key[1], value);
			}
		}
		for (Map.Entry<String, String> e : properties.withPrefix("customTexture.").entrySet()) {
			this.customTexturePaths.put("custom." + e.getKey(), e.getValue().trim());
		}

		this.loadCustomUniforms(properties);

		// Textures are uploaded now: nothing can be uploaded once a render pass is open.
		for (String directive : this.customTexturePaths.values()) this.textures.packTexture(pack, directive);
		this.textures.noise(this.noiseResolution);

		// Everything is handed to the compiler before the first result is waited for.
		CompletableFuture<CompiledRenderPipeline.Pending> depthConvert = startUtility("depth_convert", DEPTH_CONVERT_FRAGMENT, GpuFormat.R32_FLOAT);
		CompletableFuture<CompiledRenderPipeline.Pending> blit = startUtility("blit", BLIT_FRAGMENT, outputFormat);
		CompletableFuture<CompiledRenderPipeline.Pending> scaledBlit = startUtility("scaled_blit", SCALED_BLIT_FRAGMENT, outputFormat);
		Map<GpuFormat, CompletableFuture<CompiledRenderPipeline.Pending>> mipBuilds = new HashMap<>();
		for (int i = 0; i < TargetSettings.COUNT; i++) {
			GpuFormat format = this.settings.format[i];
			if (this.settings.mipmap[i] && !TargetSettings.isInteger(format) && !mipBuilds.containsKey(format)) {
				mipBuilds.put(format, startUtility("mip_" + format.name().toLowerCase(Locale.ROOT), MIP_FRAGMENT, format));
			}
		}
		List<FullscreenBuild> beginBuilds = new ArrayList<>();
		List<FullscreenBuild> shadowcompBuilds = new ArrayList<>();
		for (ProgramSource s : beginSources) beginBuilds.add(this.startFullscreen(s, Stage.BEGIN, false));
		for (ProgramSource s : shadowcompSources) shadowcompBuilds.add(this.startFullscreen(s, Stage.SHADOWCOMP, false));
		List<FullscreenBuild> prepareBuilds = new ArrayList<>();
		List<FullscreenBuild> deferredBuilds = new ArrayList<>();
		List<FullscreenBuild> compositeBuilds = new ArrayList<>();
		for (ProgramSource s : prepareSources) prepareBuilds.add(this.startFullscreen(s, Stage.PREPARE, false));
		for (ProgramSource s : deferredSources) deferredBuilds.add(this.startFullscreen(s, Stage.DEFERRED, false));
		for (ProgramSource s : compositeSources) compositeBuilds.add(this.startFullscreen(s, Stage.COMPOSITE, false));
		FullscreenBuild finalBuild = finalSource == null ? null : this.startFullscreen(finalSource, Stage.COMPOSITE, true);
		this.warmUp.addAll(KnownVariants.entries());

		this.depthConvert = finishUtility("depth_convert", depthConvert);
		this.blit = finishUtility("blit", blit);
		this.scaledBlit = finishUtility("scaled_blit", scaledBlit);
		for (Map.Entry<GpuFormat, CompletableFuture<CompiledRenderPipeline.Pending>> e : mipBuilds.entrySet()) {
			this.mipPipelines.put(e.getKey(), finishUtility("mip", e.getValue()));
		}
		for (FullscreenBuild build : beginBuilds) this.addFullscreen(this.begin, build);
		for (FullscreenBuild build : shadowcompBuilds) this.addFullscreen(this.shadowcomp, build);
		for (FullscreenBuild build : prepareBuilds) this.addFullscreen(this.prepare, build);
		for (FullscreenBuild build : deferredBuilds) this.addFullscreen(this.deferred, build);
		for (FullscreenBuild build : compositeBuilds) this.addFullscreen(this.composite, build);
		this.finalPass = this.finishFullscreen(finalBuild);

		// Copies of the depth buffers are only made where something reads them.
		List<FullscreenPass> late = new ArrayList<>(this.composite);
		if (this.finalPass != null) late.add(this.finalPass);
		List<FullscreenPass> early = new ArrayList<>(this.begin);
		early.addAll(this.shadowcomp);
		early.addAll(this.prepare);
		early.addAll(this.deferred);
		this.readsFullDepth = samples(late, "depthtex0");
		this.readsSolidDepth = samples(early, "depthtex0", "depthtex1", "depthtex2") || samples(late, "depthtex1", "depthtex2") || this.geometryMentions("depthtex");
		if (this.readsCenterDepth || this.geometryMentions(CENTER_DEPTH)) {
			this.centerDepth = new CenterDepth();
			this.readsSolidDepth = true;
		}
		List<FullscreenPass> all = new ArrayList<>(early);
		all.addAll(late);
		this.copiesShadowDepth = this.shadowSettings != null && this.directives.flag("shadowTranslucent", true)
			&& (samples(all, "shadowtex1", "shadowtex1HW") || this.geometryMentions("shadowtex1") || this.geometryMentions("watershadow"));

		ReShader.LOGGER.info(
			"Loaded pack '{}' for {}: geometry targets {}, {} prepare, {} deferred, {} composite, final {}, shadows {}",
			pack.name(), dimensionFolder == null || dimensionFolder.isEmpty() ? "every dimension" : dimensionFolder,
			this.describeLayouts(), this.prepare.size(), this.deferred.size(), this.composite.size(), this.finalPass != null,
			this.shadowSettings == null ? "off" : this.shadowSettings.resolution + "px over " + this.shadowSettings.distance + " blocks, "
				+ (this.shadowCulling == CULL_DISTANCE || !ShadowCuller.viewCulling ? "all casters in range" : this.shadowCulling == CULL_SAFE_ZONE ? "casters by view and safe zone" : "casters by view")
		);
	}

	// ------------------------------------------------------------------------------------------
	// Loading
	// ------------------------------------------------------------------------------------------

	/** The targets, out of those geometry may be drawn into, that a part of the pack's geometry programs writes. */
	private Layout layoutOf(TreeSet<Integer> allowed, Predicate<ProgramId> part) {
		TreeSet<Integer> attached = new TreeSet<>();
		for (ProgramId id : ProgramId.VALUES) {
			if (id.isShadow() || !part.test(id)) continue;
			ProgramSource source = this.resolve(id);
			if (source == null) {
				// drawn with the game's own shader, which has the one output
				attached.add(0);
				continue;
			}
			for (int buffer : drawBuffers(source)) {
				if (allowed.contains(buffer)) attached.add(buffer);
			}
		}
		if (attached.isEmpty()) attached.add(0);
		if (attached.size() > MAX_ATTACHMENTS) {
			this.warnOnce("The pack draws geometry into " + attached.size() + " colour targets at a time; a pass holds " + MAX_ATTACHMENTS + ", and the last are left out");
			while (attached.size() > MAX_ATTACHMENTS) attached.pollLast();
		}

		// Colour from shaders that are not the pack's goes where the pack's plainest program puts its own.
		int first = attached.first();
		ProgramSource plain = this.resolve(ProgramId.TEXTURED);
		if (first != 0 && plain != null) {
			int[] buffers = drawBuffers(plain);
			if (buffers.length > 0 && attached.contains(buffers[0])) first = buffers[0];
		}
		return new Layout(attached, first);
	}

	private String describeLayouts() {
		Layout world = this.layouts[Phase.SOLID.ordinal()], sky = this.layouts[Phase.SKY.ordinal()], hand = this.layouts[Phase.HAND.ordinal()];
		String text = Arrays.toString(world.targets);
		if (sky != world) text += ", sky " + Arrays.toString(sky.targets);
		if (hand != world) text += ", hand " + Arrays.toString(hand.targets);
		return text;
	}

	private static int[] drawBuffers(ProgramSource source) {
		int[] buffers = source.drawBuffers();
		return buffers != null ? buffers : DEFAULT_DRAW_BUFFERS;
	}

	/** Whether a program reads depthtex2, the depth of the world with neither the hands nor anything see-through. */
	private static boolean readsDepthWithoutHands(ProgramSource source) {
		try {
			return source.fragment().contains("depthtex2") || source.vertex().contains("depthtex2");
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** Whether one of the programs binds a sampler of one of these names. */
	private static boolean samples(List<FullscreenPass> passes, String... names) {
		for (FullscreenPass p : passes) {
			for (String sampler : p.samplers) {
				for (String name : names) {
					if (sampler.equals(name)) return true;
				}
			}
		}
		return false;
	}

	/** Whether the text of one of the pack's geometry programs has this in it; they are only translated when first drawn with. */
	private boolean geometryMentions(String text) {
		for (Optional<ProgramSource> program : this.programs.values()) {
			if (program.isEmpty()) continue;
			try {
				ProgramSource source = program.get();
				if (source.fragment().contains(text) || source.vertex() != null && source.vertex().contains(text)) return true;
			} catch (RuntimeException e) {
				// It does not preprocess, so nothing is drawn with it either; that is reported where it is compiled.
			}
		}
		return false;
	}

	private void collectConsts(ProgramSource source, Map<String, String> consts) {
		try {
			consts.putAll(source.constDirectives());
		} catch (RuntimeException e) {
			this.warnOnce("Program " + source.name + " failed to preprocess: " + e.getMessage());
		}
	}

	private void applyConsts(Map<String, String> consts) {
		this.noiseResolution = (int) parseFloat(consts.get("noiseTextureResolution"), 256.0f);
		this.uniforms.sunPathRotation = parseFloat(consts.get("sunPathRotation"), 0.0f);
		this.uniforms.wetnessHalflife = parseFloat(consts.get("wetnessHalflife"), 600.0f);
		this.uniforms.drynessHalflife = parseFloat(consts.get("drynessHalflife"), 200.0f);
		this.uniforms.eyeBrightnessHalflife = parseFloat(consts.get("eyeBrightnessHalflife"), 10.0f);
		this.uniforms.centerDepthHalflife = parseFloat(consts.get("centerDepthHalflife"), 1.0f);
	}

	private void loadCustomUniforms(PropertiesFile properties) {
		Map<String, String> definitions = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : properties.all().entrySet()) {
			if (e.getKey().startsWith("uniform.") || e.getKey().startsWith("variable.")) definitions.put(e.getKey(), e.getValue());
		}
		if (definitions.isEmpty()) return;
		for (String definition : definitions.values()) this.readsCenterDepth |= definition.contains(CENTER_DEPTH);

		Map<String, String> macros = this.pack.propertyMacros();
		CustomUniforms uniforms = new CustomUniforms(definitions, this.uniforms.data(), name -> {
			Double constant = BiomeInfo.constant(name);
			if (constant != null) return constant;
			String macro = macros.get(name);
			if (macro == null) return null;
			try {
				return Double.parseDouble(macro.trim());
			} catch (NumberFormatException e) {
				return null;
			}
		}, this::warnOnce);
		if (uniforms.isEmpty()) return;

		this.custom = uniforms;
		this.customData = MemoryUtil.memCalloc(uniforms.block().byteSize());
		this.customBuffer = RenderSystem.getDevice().createBuffer(() -> "ReShader custom uniforms", 136, uniforms.block().byteSize());
	}

	private static float parseFloat(String text, float fallback) {
		if (text == null) return fallback;
		try {
			return Float.parseFloat(text.trim().replaceAll("[fF]$", ""));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private List<ProgramSource> findFullscreen(String prefix) {
		List<ProgramSource> list = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			ProgramSource source = this.pack.program(this.dimensionFolder, i == 0 ? prefix : prefix + i);
			if (source != null) list.add(source);
		}
		return list;
	}

	private void addFullscreen(List<FullscreenPass> list, FullscreenBuild build) {
		FullscreenPass pass = this.finishFullscreen(build);
		if (pass != null) list.add(pass);
	}

	private void warnOnce(String message) {
		if (this.warned.add(message)) ReShader.LOGGER.warn(message);
	}

	private ProgramSource resolve(ProgramId id) {
		for (ProgramId p = id; p != null; p = p.fallback) {
			Optional<ProgramSource> source = this.programs.get(p);
			if (source != null && source.isPresent()) return source.get();
		}
		return null;
	}

	// ------------------------------------------------------------------------------------------
	// Pipeline construction
	// ------------------------------------------------------------------------------------------

	private static Identifier pipelineId(String kind, String name) {
		String clean = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
		return Identifier.fromNamespaceAndPath(ReShader.MOD_ID, kind + "/" + (nextId++) + "/" + clean);
	}

	/**
	 * Hands a pipeline to the compiler threads. Turning GLSL into a pipeline takes a tenth of a
	 * second and more; started early and side by side, most of that is over by the time the
	 * render thread asks for the result.
	 */
	private static CompletableFuture<CompiledRenderPipeline.Pending> startCompile(RenderPipeline pipeline, ShaderSource source) {
		long start = System.nanoTime();
		compileCount++;
		COMPILER.submitted = null;
		CompletableFuture<CompiledRenderPipeline.Pending> compiling = RenderSystem.getDevice().compilePipeline(pipeline, source, COMPILER)
			.whenComplete((pending, error) -> COMPILE_NANOS.addAndGet(System.nanoTime() - start));
		if (COMPILER.submitted != null) JOBS.put(compiling, COMPILER.submitted);
		return compiling;
	}

	/** Waits for a pipeline handed to {@link #startCompile}; null when it did not compile. */
	private static CompiledRenderPipeline finishCompile(CompletableFuture<CompiledRenderPipeline.Pending> compiling) {
		long start = System.nanoTime();
		try {
			// What no compiler thread has picked up yet is quicker done here than waited for.
			Runnable job = JOBS.remove(compiling);
			if (job != null && !compiling.isDone()) COMPILER.runIfWaiting(job);
			CompiledRenderPipeline.Pending pending = compiling.join();
			return pending == null ? null : pending.finishCompile();
		} finally {
			waitNanos += System.nanoTime() - start;
		}
	}

	/** Whether a pipeline handed to {@link #startCompile} still waits for a compiler thread. */
	private static boolean waitsForCompiler(CompletableFuture<CompiledRenderPipeline.Pending> compiling) {
		Runnable job = JOBS.get(compiling);
		return job != null && COMPILER.isWaiting(job);
	}

	private static CompiledRenderPipeline compile(RenderPipeline pipeline, ShaderSource source) {
		return finishCompile(startCompile(pipeline, source));
	}

	/** Closes a pipeline nobody waits for any more, once the compiler is done with it. */
	private static void discard(CompletableFuture<CompiledRenderPipeline.Pending> compiling) {
		JOBS.remove(compiling);
		compiling.whenComplete((pending, error) -> {
			if (pending == null) return;
			Minecraft.getInstance().execute(() -> {
				CompiledRenderPipeline compiled = pending.finishCompile();
				if (compiled != null) compiled.close();
			});
		});
	}

	private static ShaderTranslator.Result translate(String vertex, String fragment, ShaderTranslator.Options options) {
		long start = System.nanoTime();
		try {
			return ShaderTranslator.translate(vertex, fragment, options);
		} finally {
			translateNanos += System.nanoTime() - start;
		}
	}

	/**
	 * The compiler's threads and the pipelines waiting for one. They are threads of their own:
	 * the game's workers are busy building chunks just when a world appears.
	 */
	private static final class Compiler implements Executor {
		private final LinkedBlockingDeque<Runnable> waiting = new LinkedBlockingDeque<>();
		/** What the render thread last handed over; lets it find its job again. */
		Runnable submitted;

		Compiler(int threads) {
			for (int i = 0; i < threads; i++) {
				Thread thread = new Thread(this::work, "ReShader pipeline compiler " + (i + 1));
				thread.setDaemon(true);
				thread.start();
			}
		}

		private void work() {
			while (true) {
				try {
					this.waiting.take().run();
				} catch (InterruptedException e) {
					return;
				} catch (Throwable t) {
					ReShader.LOGGER.error("A pipeline compiler task failed", t);
				}
			}
		}

		@Override
		public void execute(Runnable job) {
			this.submitted = job;
			this.waiting.addLast(job);
		}

		boolean isWaiting(Runnable job) {
			return this.waiting.contains(job);
		}

		/** Runs a job on the calling thread if no compiler thread has started it. */
		void runIfWaiting(Runnable job) {
			if (this.waiting.remove(job)) job.run();
		}
	}

	private static final Compiler COMPILER = new Compiler(Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 2)));
	/** The compiler job behind each pipeline that has not been waited for yet; render thread only. */
	private static final Map<CompletableFuture<CompiledRenderPipeline.Pending>, Runnable> JOBS = new IdentityHashMap<>();

	// What building pipelines has cost since the game started; read by the dev harness.
	private static final AtomicLong COMPILE_NANOS = new AtomicLong();
	private static long waitNanos;
	private static long translateNanos;
	private static int compileCount;

	static String buildStats() {
		return compileCount + " pipelines: " + translateNanos / 1_000_000L + " ms translating, " + COMPILE_NANOS.get() / 1_000_000L
			+ " ms compiling in the background, " + waitNanos / 1_000_000L + " ms waited for";
	}

	private static BindGroupLayout layoutOf(Map<String, UniformType> uniforms) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder();
		for (Map.Entry<String, UniformType> e : uniforms.entrySet()) builder.withUniform(e.getKey(), e.getValue());
		return builder.build();
	}

	private static ColorTargetState masked(GpuFormat format) {
		return new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_NONE);
	}

	private static CompletableFuture<CompiledRenderPipeline.Pending> startUtility(String name, String fragment, GpuFormat format) {
		Map<String, UniformType> uniforms = new LinkedHashMap<>();
		uniforms.put("rs_source", UniformType.COMBINED_IMAGE_SAMPLER);
		RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
			pipelineId("util", name),
			Map.of(ShaderType.VERTEX, GeneratedSource.ID, ShaderType.FRAGMENT, GeneratedSource.ID),
			ShaderDefines.EMPTY,
			List.of(layoutOf(uniforms)),
			new ColorTargetState[]{new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_ALL)},
			null,
			PolygonMode.FILL,
			false,
			new VertexFormat[16],
			PrimitiveTopology.TRIANGLES,
			0,
			0
		);
		return startCompile(pipeline, new GeneratedSource(UTIL_VERTEX, fragment));
	}

	private static CompiledRenderPipeline finishUtility(String name, CompletableFuture<CompiledRenderPipeline.Pending> compiling) {
		CompiledRenderPipeline compiled = finishCompile(compiling);
		if (compiled == null) throw new IllegalStateException("ReShader utility pipeline '" + name + "' failed to compile");
		return compiled;
	}

	/** A fullscreen program on its way through the compiler. */
	private record FullscreenBuild(
		ProgramSource source, Stage stage, int[] written, ShaderTranslator.Result result, CompletableFuture<CompiledRenderPipeline.Pending> compiling
	) {
	}

	/** Translates a fullscreen program and starts compiling it; null when the program cannot be used. */
	private FullscreenBuild startFullscreen(ProgramSource source, Stage stage, boolean isFinal) {
		try {
			int[] buffers = isFinal ? new int[]{0} : drawBuffers(source);
			String vertex = source.vertex() != null ? source.vertex() : DEFAULT_FULLSCREEN_VERTEX;
			this.readsCenterDepth |= vertex.contains(CENTER_DEPTH) || source.fragment().contains(CENTER_DEPTH);
			// A shadowcomp program draws to the shadow colour targets; its buffers are numbered among those.
			boolean toShadow = stage == Stage.SHADOWCOMP;
			int targetCount = toShadow ? ShadowSettings.COLOR_COUNT : TargetSettings.COUNT;

			ShaderTranslator.Options options = new ShaderTranslator.Options();
			options.name = source.name;
			PackDirectives.Scale scale = isFinal ? null : this.directives.scale(source.name);
			options.adapter = scale == null ? FullscreenAdapter.INSTANCE : FullscreenAdapter.scaled(scale.scale(), scale.offsetX(), scale.offsetY());
			options.drawBuffers = buffers;
			options.volume = name -> this.volume(stage, name);
			if (this.custom != null) options.customUniforms = this.custom.block();

			// First pass: find out which of the declared draw buffers the shader really writes.
			final int[] declared = buffers;
			options.attachmentLocation = isFinal ? (i -> i == 0 ? 0 : -1) : (i -> indexOf(declared, i));
			ShaderTranslator.Result result = translate(vertex, source.fragment(), options);

			int[] written;
			if (isFinal) {
				written = new int[0];
			} else {
				List<Integer> list = new ArrayList<>();
				for (int k = 0; k < declared.length && list.size() < MAX_ATTACHMENTS; k++) {
					int target = declared[k];
					if (target < 0 || target >= targetCount || list.contains(target)) continue;
					if (result.writtenLocations.contains(k)) list.add(target);
				}
				written = list.stream().mapToInt(Integer::intValue).toArray();
				if (written.length == 0) {
					this.warnOnce("Program " + source.name + " writes no render target; skipping it");
					return null;
				}
				if (written.length != declared.length || !Arrays.equals(written, declared)) {
					final int[] w = written;
					options.attachmentLocation = i -> indexOf(w, i);
					result = translate(vertex, source.fragment(), options);
				}
			}

			Map<String, UniformType> uniforms = new LinkedHashMap<>();
			if (result.usesFrameBlock) uniforms.put(BuiltinUniforms.BLOCK_NAME, UniformType.UNIFORM_BUFFER);
			if (result.usesCustomBlock) uniforms.put(CustomUniforms.BLOCK_NAME, UniformType.UNIFORM_BUFFER);
			for (String sampler : result.samplers.keySet()) uniforms.put(sampler, UniformType.COMBINED_IMAGE_SAMPLER);

			ColorTargetState[] states;
			if (isFinal) {
				states = new ColorTargetState[]{new ColorTargetState(Optional.empty(), this.outputFormat, ColorTargetState.WRITE_ALL)};
			} else {
				states = new ColorTargetState[written.length];
				for (int k = 0; k < written.length; k++) {
					if (toShadow) {
						states[k] = new ColorTargetState(Optional.empty(), this.shadowSettings.colorFormat[written[k]], ColorTargetState.WRITE_ALL);
						this.shadowAlternates |= 1 << written[k];
						continue;
					}
					states[k] = new ColorTargetState(Optional.empty(), this.settings.format[written[k]], ColorTargetState.WRITE_ALL);
					this.usedTargets[written[k]] = true;
					this.flippedTargets[written[k]] = true;
				}
			}
			for (String sampler : result.samplers.keySet()) {
				int index = colortexIndex(sampler);
				if (index >= 0) this.usedTargets[index] = true;
			}

			RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
				pipelineId("fullscreen", source.name),
				Map.of(ShaderType.VERTEX, GeneratedSource.ID, ShaderType.FRAGMENT, GeneratedSource.ID),
				ShaderDefines.EMPTY,
				List.of(layoutOf(uniforms)),
				states,
				null,
				PolygonMode.FILL,
				false,
				new VertexFormat[16],
				PrimitiveTopology.TRIANGLES,
				0,
				0
			);
			if (ShaderRenderer.DUMP_ALL) ShaderRenderer.dumpFailure(source.name, result.vertex, result.fragment);
			return new FullscreenBuild(source, stage, written, result, startCompile(pipeline, new GeneratedSource(result.vertex, result.fragment)));
		} catch (RuntimeException e) {
			this.warnOnce("Program " + source.name + " could not be translated: " + e);
			return null;
		}
	}

	private FullscreenPass finishFullscreen(FullscreenBuild build) {
		if (build == null) return null;
		ProgramSource source = build.source;
		ShaderTranslator.Result result = build.result;
		CompiledRenderPipeline compiled = null;
		try {
			compiled = finishCompile(build.compiling);
		} catch (RuntimeException e) {
			this.warnOnce("Program " + source.name + " could not be compiled: " + e);
		}
		if (compiled == null) {
			this.warnOnce("Program " + source.name + " failed to compile; skipping it");
			ShaderRenderer.dumpFailure(source.name, result.vertex, result.fragment);
			return null;
		}
		if (build.stage == Stage.SHADOWCOMP) {
			return new FullscreenPass(
				source.name, build.written, build.written.clone(), this.directives.scale(source.name),
				result.samplers.keySet().toArray(new String[0]), new int[0], result.usesFrameBlock, result.usesCustomBlock, compiled
			);
		}
		int[] mipTargets = new int[0];
		try {
			mipTargets = TargetSettings.mipmapped(source.constDirectives());
		} catch (RuntimeException e) {
			// reported when the program was translated
		}
		// What is drawn to changes places with what was read, unless the pack has it otherwise.
		List<Integer> flipped = new ArrayList<>();
		for (int target = 0; target < TargetSettings.COUNT; target++) {
			Boolean flip = this.directives.flip(source.name, "colortex" + target);
			if (flip == null && target < 8) flip = this.directives.flip(source.name, legacyName("colortex" + target));
			if (flip != null ? flip : indexOf(build.written, target) >= 0) flipped.add(target);
		}
		return new FullscreenPass(
			source.name, build.written, flipped.stream().mapToInt(Integer::intValue).toArray(), this.directives.scale(source.name),
			result.samplers.keySet().toArray(new String[0]), mipTargets, result.usesFrameBlock, result.usesCustomBlock, compiled
		);
	}

	private static int indexOf(int[] array, int value) {
		for (int i = 0; i < array.length; i++) {
			if (array[i] == value) return i;
		}
		return -1;
	}

	private static int colortexIndex(String sampler) {
		if (!sampler.startsWith("colortex")) return -1;
		try {
			int index = Integer.parseInt(sampler.substring(8));
			return index >= 0 && index < TargetSettings.COUNT ? index : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// ------------------------------------------------------------------------------------------
	// Geometry pipeline variants
	// ------------------------------------------------------------------------------------------

	Variant variantFor(PipelineInfo info, Phase phase) {
		Variant[] variants = this.variantsOf(info);
		int index = phase.ordinal();
		Variant variant = variants[index];
		if (variant == null) {
			VariantTask task = info.pending == null ? null : info.pending[index];
			if (task != null) {
				info.pending[index] = null;
			} else {
				task = this.startVariant(info, phase);
				// Next time this one is started before anything waits for it.
				if (task.compiling != null) KnownVariants.note(info.source.getLocation(), phase);
			}
			variant = this.finishVariant(task);
			variants[index] = variant;
		}
		return variant;
	}

	/** The variants of a pipeline built for this pack, emptied when they were built for another. */
	private Variant[] variantsOf(PipelineInfo info) {
		Variant[] variants = info.variants;
		int assignments = PipelineAssignments.revision();
		if (info.assignments != assignments) {
			// Another mod (re)assigned programs; only pipelines whose own assignment changed are rebuilt.
			info.assignments = assignments;
			ProgramId main = PipelineAssignments.main(info.source);
			ProgramId shadow = PipelineAssignments.shadow(info.source);
			if (main != info.assignedMain || shadow != info.assignedShadow) {
				info.assignedMain = main;
				info.assignedShadow = shadow;
				if (variants != null) info.generation = -1;
			}
		}
		if (variants == null || info.generation != this.generation) {
			if (variants != null) {
				for (Variant old : variants) {
					if (old != null && old.owned) old.pipeline.close();
					if (old != null && old.overlay != null) old.overlay.pipeline.close();
				}
			}
			variants = info.variants = new Variant[Phase.VALUES.length];
			// What was on its way belongs to whoever started it and is disposed of there.
			info.pending = null;
			info.generation = this.generation;
		}
		return variants;
	}

	/** A variant on its way: decided upon, and being compiled unless nothing needed compiling. */
	static final class VariantTask {
		final PipelineInfo info;
		final Phase phase;
		/** The outcome when nothing needs compiling. */
		Variant ready;
		CompletableFuture<CompiledRenderPipeline.Pending> compiling;
		/** The pack program being compiled; null while it is the pipeline's own shaders. */
		ProgramSource program;
		ProgramMapping.Target target;
		long bindings;
		/** The translated program, kept for the report should it not compile. */
		String vertex, fragment;
		/** This is the second draw of a pipeline, which lays the enchantment glint over the first. */
		boolean glint;
		/** That second draw, where the pipeline has one. */
		VariantTask overlay;

		VariantTask(PipelineInfo info, Phase phase) {
			this.info = info;
			this.phase = phase;
		}
	}

	/** Decides how a pipeline is drawn in a phase and starts compiling what that takes. Never waits. */
	private VariantTask startVariant(PipelineInfo info, Phase phase) {
		RenderPipeline source = info.source;
		boolean shadow = phase == Phase.SHADOW;
		VariantTask task = new VariantTask(info, phase);
		if (!shadow && this.hidden(source, phase)) {
			task.ready = this.nullVariant(source, phase);
			return task;
		}
		try {
			task.target = ProgramMapping.classify(source, phase, info.assignedMain, info.assignedShadow);
			if (task.target != null) {
				ProgramSource program = this.resolve(task.target.program());
				if (program != null) {
					this.startPackVariant(task, program, shadow);
					this.unfinished.add(task);
					if (!shadow) task.overlay = this.startGlintOverlay(task);
					return task;
				}
			}
		} catch (RuntimeException e) {
			this.warnOnce("Could not build a pack pipeline for " + source.getLocation() + ": " + e);
		}
		this.startFallback(task);
		return task;
	}

	/**
	 * The game draws an enchanted thing once, glint and all. A pack has a program for the thing and another for
	 * its glint, so here it is drawn twice: this starts the second draw, of the glint alone, added to what the
	 * first left wherever it is exactly as far away.
	 *
	 * @return null where the pipeline has no glint or the pack no program to draw it with
	 */
	private VariantTask startGlintOverlay(VariantTask main) {
		RenderPipeline source = main.info.source;
		// What the draw was given as push constants is not there to give again.
		if (source.getDepthStencilState() == null || source.pushConstantSize() > 0 || !isGlint(source, layoutNames(source))) return null;
		ProgramSource program = this.resolve(ProgramId.ARMOR_GLINT);
		if (program == null) return null;

		VariantTask task = new VariantTask(main.info, main.phase);
		task.glint = true;
		task.target = new ProgramMapping.Target(ProgramId.ARMOR_GLINT, main.target.renderStage());
		try {
			this.startPackVariant(task, program, false);
			this.unfinished.add(task);
			return task;
		} catch (RuntimeException e) {
			this.warnOnce("Could not build the glint of " + source.getLocation() + ": " + e);
			return null;
		}
	}

	private Variant finishGlintOverlay(VariantTask task) {
		RenderPipeline source = task.info.source;
		CompiledRenderPipeline compiled = null;
		try {
			compiled = finishCompile(task.compiling);
		} catch (RuntimeException e) {
			this.warnOnce("Could not compile the glint of " + source.getLocation() + ": " + e);
		}
		this.unfinished.remove(task);
		if (compiled == null) {
			this.warnOnce("Program " + task.program.name + " failed to compile for the glint of " + source.getLocation() + "; it is drawn without");
			ShaderRenderer.dumpFailure(task.program.name + "_glint_" + source.getLocation().getPath(), task.vertex, task.fragment);
			return null;
		}
		logVariant(source, task.phase, task.program.name + " (glint)");
		return new Variant(compiled, task.bindings, true);
	}

	private void dropGlintOverlay(VariantTask main) {
		VariantTask task = main.overlay;
		if (task == null) return;
		main.overlay = null;
		this.unfinished.remove(task);
		if (task.compiling != null) discard(task.compiling);
	}

	/** What a pipeline is drawn with when no pack program can take it: its own shaders, or nothing. */
	private void startFallback(VariantTask task) {
		RenderPipeline source = task.info.source;
		task.program = null;
		task.compiling = null;
		task.bindings = 0L;
		this.unfinished.remove(task);
		// Its own shaders bring the glint along.
		this.dropGlintOverlay(task);

		// Only geometry a shadow program handles ends up in the shadow map.
		if (task.phase == Phase.SHADOW) {
			logVariant(source, task.phase, "(not drawn)");
			task.ready = this.nullVariant(source, task.phase);
			return;
		}
		try {
			task.compiling = this.startPassthrough(task.info, task.phase);
			this.unfinished.add(task);
			return;
		} catch (RuntimeException e) {
			this.warnOnce("Could not rebuild pipeline " + source.getLocation() + ": " + e);
		}
		this.warnOnce("Pipeline " + source.getLocation() + " cannot be drawn with the active shader pack; its geometry is skipped");
		task.ready = this.nullVariant(source, task.phase);
	}

	/** Waits for a variant that was started, falling back to the pipeline's own shaders where the pack's do not compile. */
	private Variant finishVariant(VariantTask task) {
		if (task.ready != null) return task.ready;
		RenderPipeline source = task.info.source;

		// While a compiler thread is busy with this one, the others known to be needed are sent after it.
		// If none has got to it yet, it is compiled right here instead.
		while (!task.compiling.isDone() && !waitsForCompiler(task.compiling) && this.warmUpNext()) {
			// Nothing else to do.
		}
		CompiledRenderPipeline compiled = null;
		try {
			compiled = finishCompile(task.compiling);
		} catch (RuntimeException e) {
			this.warnOnce("Could not compile a pipeline for " + source.getLocation() + ": " + e);
		}
		this.unfinished.remove(task);

		ProgramSource program = task.program;
		if (program != null) {
			if (compiled != null) {
				logVariant(source, task.phase, program.name);
				Variant variant = new Variant(compiled, task.bindings, true);
				if (task.overlay != null) variant.overlay = this.finishGlintOverlay(task.overlay);
				return variant;
			}
			boolean shadow = task.phase == Phase.SHADOW;
			this.warnOnce("Program " + program.name + " failed to compile for " + source.getLocation()
				+ (shadow ? "; that geometry casts no shadows" : "; using the game's own shader instead"));
			ShaderRenderer.dumpFailure(program.name + "_" + source.getLocation().getPath(), task.vertex, task.fragment);
			this.startFallback(task);
			return this.finishVariant(task);
		}

		if (compiled != null) {
			logVariant(source, task.phase, task.target == null ? "(own shaders)" : "(own shaders; no usable " + task.target.program().fileName + ")");
			return new Variant(compiled, 0L, true);
		}
		this.warnOnce("Pipeline " + source.getLocation() + " cannot be drawn with the active shader pack; its geometry is skipped");
		return this.nullVariant(source, task.phase);
	}

	/**
	 * Starts the next pipeline known from earlier frames or sessions, so that it is ready, or at
	 * least under way, when something is first drawn with it.
	 *
	 * @return false when there is none left
	 */
	private boolean warmUpNext() {
		KnownVariants.Entry entry = this.warmUp.poll();
		if (entry == null) return false;
		if (entry.phase() == Phase.SHADOW && this.shadowSettings == null) return true;
		int index = entry.phase().ordinal();
		for (PipelineInfo info : PipelineTracker.find(entry.location())) {
			try {
				if (this.variantsOf(info)[index] != null) continue;
				if (info.pending == null) info.pending = new VariantTask[Phase.VALUES.length];
				if (info.pending[index] == null) info.pending[index] = this.startVariant(info, entry.phase());
			} catch (RuntimeException e) {
				this.warnOnce("Could not prepare pipeline " + entry.location() + ": " + e);
			}
		}
		return true;
	}

	/** Pipelines known to be needed that have not been started yet. */
	private final ArrayDeque<KnownVariants.Entry> warmUp = new ArrayDeque<>();
	/** Variants being compiled that nothing has asked for yet. */
	private final Set<VariantTask> unfinished = new HashSet<>();

	/** Diagnostics: -Dreshader.debug.pipelines=true logs how every pipeline is routed. */
	private static final boolean LOG_PIPELINES = Boolean.getBoolean("reshader.debug.pipelines");

	private static void logVariant(RenderPipeline source, Phase phase, String outcome) {
		if (!LOG_PIPELINES) return;
		ReShader.LOGGER.info("pipeline {} [{} / {}] in {} -> {}", source.getLocation(), source.getShaders().get(ShaderType.VERTEX),
			source.getShaders().get(ShaderType.FRAGMENT), phase, outcome);
	}

	Vector4f fogColor() {
		return this.uniforms.fogColor;
	}

	float sunPathRotation() {
		return this.uniforms.sunPathRotation;
	}

	/** Parts of the game's own rendering the pack asked to remove. */
	private boolean hidden(RenderPipeline source, Phase phase) {
		String path = source.getLocation().getPath();
		if (!source.getLocation().getNamespace().equals("minecraft")) return false;
		if (path.equals("pipeline/clouds") || path.equals("pipeline/flat_clouds")) return !this.directives.vanillaClouds();
		// The blob under entities is redundant next to real shadows.
		if (path.equals("pipeline/entity_shadow")) return this.shadowSettings != null;
		return false;
	}

	private static Set<String> layoutNames(RenderPipeline pipeline) {
		Set<String> names = new HashSet<>();
		for (BindGroupLayout.UniformDescription u : BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts())) names.add(u.name());
		return names;
	}

	/** Whether a pipeline draws chunk meshes (as opposed to other geometry in the block format). */
	static boolean drawsChunks(RenderPipeline pipeline) {
		List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
		if (bindings.isEmpty() || bindings.get(0) != DefaultVertexFormat.BLOCK) return false;
		for (int i = 1; i < bindings.size(); i++) {
			if (bindings.get(i) != null && bindings.get(i).contains("ChunkPosition")) return true;
		}
		return layoutNames(pipeline).contains("ChunkSection");
	}

	/** The vertex bindings of a pipeline, with chunk meshes in the format they are currently built in. */
	private static VertexFormat[] vertexFormats(RenderPipeline pipeline) {
		VertexFormat[] formats = new VertexFormat[16];
		List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
		for (int i = 0; i < Math.min(16, bindings.size()); i++) formats[i] = bindings.get(i);
		if (TerrainFormat.isActive() && drawsChunks(pipeline)) formats[0] = TerrainFormat.EXTENDED;
		return formats;
	}

	/** The pipeline unchanged except for reading chunk meshes in the extended terrain format. */
	static CompiledRenderPipeline withExtendedTerrain(PipelineInfo info) {
		RenderPipeline source = info.source;
		RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
			pipelineId("terrain", source.getLocation().getPath()),
			source.getShaders(),
			source.getShaderDefines(),
			source.getBindGroupLayouts(),
			source.getColorTargetStates().toArray(new ColorTargetState[0]),
			source.getDepthStencilState(),
			source.getPolygonMode(),
			source.isCull(),
			vertexFormats(source),
			source.getPrimitiveTopology(),
			source.pushConstantSize(),
			source.getSortKey()
		);
		return compile(pipeline, info.shaderSource);
	}

	private static final Pattern SODIUM_GLOBALS = Pattern.compile("uniform\\s+u_Globals\\s*\\{([^{}#]*)\\}\\s*;");

	/** Reads how the installed Sodium declares its terrain uniforms, so that the block layout matches whatever version it is. */
	private static void readSodiumGlobals(HostAdapter.Config config, PipelineInfo info, Identifier vertex, Set<String> layout) {
		try {
			String main = info.shaderSource.getShader(vertex, ShaderType.VERTEX);
			config.sodiumCameraOffset = main != null && main.contains("u_CameraOffset");
			// Sodium fades new sections in by the time each appeared, which it keeps in a buffer of its own.
			boolean fade = main != null && layout.contains("u_SectionTimeInfo") && main.contains("u_CurrentTime") && main.contains("u_RegionID");
			config.sodiumFade = fade;

			ShaderSource.CachedIncludeSource include = info.shaderSource.getInclude(Identifier.fromNamespaceAndPath("sodium", "globals.glsl"));
			if (include == null || include.includeResultPtr() == 0L) return;
			ByteBuffer content = ShadercIncludeResult.create(include.includeResultPtr()).content();
			if (content == null) return;
			Matcher m = SODIUM_GLOBALS.matcher(MemoryUtil.memUTF8(content));
			if (!m.find()) return;
			String members = m.group(1).replaceAll("//[^\\n]*", "").replaceAll("\\s+", " ").trim();
			if (!members.contains("u_ModelViewMatrix") || !members.contains("u_TexCoordShrink")) return;
			config.sodiumGlobals = members;
			config.sodiumCameraOffset = members.contains("u_CameraOffset");
			config.sodiumFade = fade && members.contains("u_FadePeriodInv");
		} catch (RuntimeException e) {
			ReShader.LOGGER.debug("Could not read Sodium's uniform block", e);
		}
	}

	private HostAdapter.Config adapterConfig(PipelineInfo info, Set<String> layout, int renderStage) {
		RenderPipeline source = info.source;
		HostAdapter.Config config = new HostAdapter.Config();
		Set<String> elements = new HashSet<>();
		for (VertexFormat format : vertexFormats(source)) {
			if (format == null) continue;
			for (VertexFormatElement element : format.getElements()) elements.add(element.name());
		}
		config.elements = elements;

		ShaderDefines defines = source.getShaderDefines();
		Identifier vertex = source.getShaders().get(ShaderType.VERTEX);
		String shader = vertex == null ? "" : vertex.getPath();

		if (vertex != null && ProgramMapping.isSodiumTerrain(source, vertex)) {
			config.transform = HostAdapter.Transform.SODIUM;
			readSodiumGlobals(config, info, vertex, layout);
		} else if (layout.contains("DynamicTransforms")) {
			config.transform = HostAdapter.Transform.DYNAMIC;
			config.scoria = ProgramMapping.isScoria(vertex);
			if (config.scoria) {
				config.leavesId = BlockIds.block(Blocks.OAK_LEAVES.defaultBlockState());
				config.plantId = BlockIds.block(Blocks.SHORT_GRASS.defaultBlockState());
				config.shadowMap = this.shadowSettings != null;
				config.coarseShadowMap = this.shadowSettings != null && this.shadowSettings.coarse();
			}
			if (config.scoria && info.source.getLocation().getPath().contains("translucent")) config.waterId = BlockIds.block(Blocks.WATER.defaultBlockState());
		} else if (elements.contains("ChunkPosition")) {
			config.transform = HostAdapter.Transform.TERRAIN_INSTANCED;
		} else if (layout.contains("ChunkSection")) {
			config.transform = HostAdapter.Transform.TERRAIN_UBO;
		} else {
			throw new IllegalStateException("unknown transform source");
		}

		config.lines = source.getPrimitiveTopology() == PrimitiveTopology.LINES;
		config.overlay = elements.contains("UV1") && layout.contains("Sampler1") && !defines.flags().contains("NO_OVERLAY");
		config.modelOffset = shader.equals("core/block") || shader.equals("core/world_border");
		config.hiddenNormal = config.transform == HostAdapter.Transform.DYNAMIC && !config.scoria && !elements.contains("Normal")
			&& source.getVertexFormatBinding(0) == DefaultVertexFormat.BLOCK && source.getPrimitiveTopology() == PrimitiveTopology.QUADS;
		boolean sodium = config.transform == HostAdapter.Transform.SODIUM;
		String albedo = sodium ? "u_BlockTex" : "Sampler0";
		String lightmap = sodium ? "u_LightTex" : "Sampler2";
		config.albedoSampler = layout.contains(albedo) ? albedo : "rs_white";
		config.lightmapSampler = layout.contains(lightmap) ? lightmap : "rs_white";
		config.renderStage = renderStage;
		config.viewBob = renderStage != ProgramMapping.STAGE_HAND_SOLID && renderStage != ProgramMapping.STAGE_HAND_TRANSLUCENT;

		// The game's item shader never moves its texture by TextureMat, and its entity shader only when told to.
		// Where the same draw lays the enchantment glint over them, TextureMat moves that instead, and a pack's
		// glint program draws it in a second go.
		boolean vanilla = vertex != null && vertex.getNamespace().equals("minecraft");
		if (vanilla && shader.equals("core/item")) {
			config.textureMatrix = false;
		} else if (vanilla && shader.equals("core/entity")) {
			config.textureMatrix = defines.flags().contains("APPLY_TEXTURE_MATRIX");
		}
		config.invariant = isGlint(source, layout);

		String cutout = defines.values().get("ALPHA_CUTOUT");
		if (cutout != null) {
			config.alphaTestRef = parseFloat(cutout, 0.1f);
		} else {
			// Where the blending does not read alpha, as for the enchantment glint, a pack may write any alpha.
			float own = ownCutout(info);
			config.alphaTestRef = own > 0.0f && !blendReadsAlpha(source) ? 1.0e-6f : own;
		}
		return config;
	}

	/** Whether a pipeline lays the enchantment glint over what it draws. */
	private static boolean isGlint(RenderPipeline source, Set<String> layout) {
		return source.getShaderDefines().flags().contains("GLINT") && layout.contains("GlintSampler");
	}

	private static boolean blendReadsAlpha(RenderPipeline source) {
		List<ColorTargetState> states = source.getColorTargetStates();
		if (states.isEmpty() || states.get(0).blendFunction().isEmpty()) return true;
		BlendEquation colour = states.get(0).blendFunction().get().color();
		return readsAlpha(colour.sourceFactor()) || readsAlpha(colour.destFactor());
	}

	private static boolean readsAlpha(BlendFactor factor) {
		return factor == BlendFactor.SRC_ALPHA || factor == BlendFactor.ONE_MINUS_SRC_ALPHA || factor == BlendFactor.SRC_ALPHA_SATURATE;
	}

	private static final Pattern OWN_DISCARD = Pattern.compile("if\\s*\\(\\s*[\\w.]+\\.a\\s*(<=?|==)\\s*([0-9]*\\.?[0-9]+)\\s*\\)\\s*\\{?\\s*discard\\b");
	private static final Map<Identifier, Float> OWN_CUTOUTS = new HashMap<>();

	/**
	 * The alpha below which a pipeline's own fragment shader throws fragments away without being told to by a
	 * define: the game's particle, text and block-breaking shaders do, and so may a mod's. A pack's program drawn
	 * in its place has to do the same, or the clear corners of a particle come out solid.
	 */
	private static float ownCutout(PipelineInfo info) {
		Identifier fragment = info.source.getShaders().get(ShaderType.FRAGMENT);
		if (fragment == null) return 0.0f;
		synchronized (OWN_CUTOUTS) {
			Float known = OWN_CUTOUTS.get(fragment);
			if (known != null) return known;
		}
		float found = 0.0f;
		try {
			String text = info.shaderSource.getShader(fragment, ShaderType.FRAGMENT);
			Matcher m = text == null ? null : OWN_DISCARD.matcher(text);
			// "alpha == 0" is kept as the smallest test there is.
			if (m != null && m.find()) found = m.group(1).equals("==") ? 1.0e-6f : Math.max(parseFloat(m.group(2), 0.0f), 1.0e-6f);
		} catch (RuntimeException e) {
			ReShader.LOGGER.debug("Could not read the fragment shader {}", fragment, e);
		}
		synchronized (OWN_CUTOUTS) {
			OWN_CUTOUTS.put(fragment, found);
		}
		return found;
	}

	/** Translates a pack program for a pipeline and starts compiling it. */
	private void startPackVariant(VariantTask task, ProgramSource program, boolean shadow) {
		PipelineInfo info = task.info;
		ProgramMapping.Target target = task.target;
		RenderPipeline source = info.source;
		Set<String> layout = layoutNames(source);
		HostAdapter.Config config = this.adapterConfig(info, layout, target.renderStage());
		config.shadow = shadow;
		if (task.glint) {
			// The glint alone: its texture, moved along by TextureMat, and nothing of what it lies on.
			boolean special = source.getShaderDefines().flags().contains("GLINT_SPECIAL") && config.elements.contains("UV3");
			config.albedoSampler = "GlintSampler";
			config.texCoord = special ? "UV3" : "UV0";
			config.textureMatrix = true;
			config.overlay = false;
			// Drawn wherever it is no farther away than the thing (glintDepth), it would also lie on what the thing's texture cuts away.
			config.glintCutout = !GLINT_EXACT && config.elements.contains("UV0") && layout.contains("Sampler0") ? config.alphaTestRef : 0.0f;
			config.alphaTestRef = 0.0f;
		}

		// The colour targets of the pass: shadowcolorN for the shadow pass, colortexN otherwise.
		final int[] targets = shadow ? this.shadowColorTargets : this.layouts[task.phase.ordinal()].targets;
		final int[] slots = shadow ? this.shadowSlot : this.layouts[task.phase.ordinal()].slot;
		final String bufferPrefix = shadow ? "shadowcolor" : "colortex";

		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = program.name;
		boolean sodium = config.transform == HostAdapter.Transform.SODIUM;
		options.adapter = config.scoria
			? new ScoriaAdapter(config, new ScoriaAdapter.Source(ScoriaCompat.varyings(), ScoriaCompat.vertexSource(), ScoriaCompat.fragmentSource()))
			: sodium ? new SodiumAdapter(config) : new HostAdapter(config);
		options.drawBuffers = drawBuffers(program);
		options.attachmentLocation = i -> i >= 0 && i < slots.length ? slots[i] : -1;
		options.shadowPass = shadow;
		options.hasHostTextures = true;
		options.volume = name -> this.volume(Stage.GBUFFERS, name);
		options.ownTexture = name -> this.packTexture(Stage.GBUFFERS, name, false) != null;
		if (this.custom != null) options.customUniforms = this.custom.block();
		if (config.alphaTestRef > 0.0f) options.alphaTest = config.alphaTestRef;
		PackDirectives.AlphaTest alphaTest = this.directives.alphaTest(program.name);
		if (alphaTest != null) {
			// The comparison is "alpha > reference" in all but exotic packs; other functions are treated the same.
			options.alphaTest = alphaTest.enabled() ? Math.max(alphaTest.reference(), 1.0e-6f) : Float.NaN;
			config.alphaTestRef = alphaTest.enabled() ? alphaTest.reference() : 0.0f;
		}

		String vertex = program.vertex() != null ? program.vertex() : DEFAULT_GEOMETRY_VERTEX;
		ShaderTranslator.Result result = translate(vertex, program.fragment(), options);

		Map<String, UniformType> extra = new LinkedHashMap<>();
		long bindings = 0L;
		if (result.usesFrameBlock && !layout.contains(BuiltinUniforms.BLOCK_NAME)) {
			extra.put(BuiltinUniforms.BLOCK_NAME, UniformType.UNIFORM_BUFFER);
			bindings |= this.bindingBit(BuiltinUniforms.BLOCK_NAME);
		}
		if (result.usesCustomBlock) {
			extra.put(CustomUniforms.BLOCK_NAME, UniformType.UNIFORM_BUFFER);
			bindings |= this.bindingBit(CustomUniforms.BLOCK_NAME);
		}
		for (String sampler : result.samplers.keySet()) {
			if (layout.contains(sampler)) continue;
			extra.put(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
			bindings |= this.bindingBit(sampler);
		}
		// Bound on every pass by the game; the adapter may read them even when the host shader did not.
		if (!sodium) {
			for (String block : new String[]{"Projection", "Globals"}) {
				if (!layout.contains(block)) extra.put(block, UniformType.UNIFORM_BUFFER);
			}
		}

		List<BindGroupLayout> layouts = new ArrayList<>(source.getBindGroupLayouts());
		if (!extra.isEmpty()) layouts.add(layoutOf(extra));

		List<ColorTargetState> sourceStates = source.getColorTargetStates();
		ColorTargetState base = sourceStates.isEmpty() ? null : sourceStates.get(0);
		// The glint is added, as the game used to add it when it still drew it on its own.
		if (task.glint && base != null) base = new ColorTargetState(Optional.of(BlendFunction.GLINT), base.format(), base.writeMask());
		ColorTargetState[] states = new ColorTargetState[targets.length];
		BlendFunction shared = this.sharedBlend(program.name, base, targets, bufferPrefix);
		for (int slot = 0; slot < states.length; slot++) {
			GpuFormat format = shadow ? this.shadowSettings.colorFormat[targets[slot]] : this.settings.format[targets[slot]];
			if (base == null || !result.writtenLocations.contains(slot)) {
				states[slot] = masked(format);
			} else {
				Optional<BlendFunction> blend = base.blendFunction();
				PackDirectives.Blend override = this.directives.blend(program.name, bufferPrefix + targets[slot]);
				if (override != null) {
					blend = toBlendFunction(override);
					// The renderer supports one blend function per pipeline (plus "off" per target).
					if (blend.isPresent() && shared != null && !shared.equals(blend.get())) blend = Optional.of(shared);
				}
				if (!DeviceFeatures.blendable(format)) blend = Optional.empty();
				if (blend.isPresent() && shared == null) shared = blend.get();
				states[slot] = new ColorTargetState(blend, format, base.writeMask());
			}
		}

		RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
			pipelineId("pack", program.name + "/" + source.getLocation().getPath()),
			Map.of(ShaderType.VERTEX, GeneratedSource.ID, ShaderType.FRAGMENT, GeneratedSource.ID),
			ShaderDefines.EMPTY,
			layouts,
			states,
			// Shadow maps keep depth the conventional way round, and both faces of everything cast shadows.
			shadow ? new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true) : task.glint ? glintDepth(source.getDepthStencilState()) : source.getDepthStencilState(),
			source.getPolygonMode(),
			!shadow && source.isCull(),
			vertexFormats(source),
			source.getPrimitiveTopology(),
			source.pushConstantSize(),
			source.getSortKey()
		);

		if (ShaderRenderer.DUMP_ALL) {
			ShaderRenderer.dumpFailure((shadow ? "shadow_" : task.glint ? "glint_" : "") + program.name + "_" + source.getLocation().getPath(), result.vertex, result.fragment);
		}
		task.program = program;
		task.bindings = bindings;
		task.vertex = result.vertex;
		task.fragment = result.fragment;
		task.compiling = startCompile(pipeline, new GeneratedSource(result.vertex, result.fragment));
	}

	/** {@code -Dreshader.glint.exact=true}: the glint only where its depth is exactly the thing's, as before 0.1.32, to compare. */
	private static final boolean GLINT_EXACT = Boolean.getBoolean("reshader.glint.exact");
	/**
	 * How far the glint is drawn in front of where its program puts it, in steps of the depth's slope. A pack may
	 * shift the thing by part of a pixel from frame to frame for its anti-aliasing and not its glint (Super Duper
	 * Vanilla's hand), and then the two are never exactly equally far away.
	 */
	private static final float GLINT_SLOPE_BIAS = 2.0f;

	/**
	 * Where the thing itself was drawn, and leaving its depth alone: no farther away than what is there, by a
	 * little. Exactly as far away is what the game asked for when it drew the glint on its own, and it only holds
	 * where a pack works out both places in the same way.
	 */
	static DepthStencilState glintDepth(DepthStencilState source) {
		if (GLINT_EXACT) return new DepthStencilState(CompareOp.EQUAL, false, source.depthBiasScaleFactor(), source.depthBiasConstant());
		// The game's depth grows towards the camera; a pipeline that tests the other way round is taken at its word.
		boolean nearIsLess = source.depthTest() == CompareOp.LESS_THAN || source.depthTest() == CompareOp.LESS_THAN_OR_EQUAL;
		return new DepthStencilState(
			nearIsLess ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.GREATER_THAN_OR_EQUAL, false,
			source.depthBiasScaleFactor() + (nearIsLess ? -GLINT_SLOPE_BIAS : GLINT_SLOPE_BIAS), source.depthBiasConstant()
		);
	}

	private static Optional<BlendFunction> toBlendFunction(PackDirectives.Blend blend) {
		if (!blend.enabled()) return Optional.empty();
		try {
			return Optional.of(new BlendFunction(
				BlendFactor.valueOf(blend.srcColor()), BlendFactor.valueOf(blend.dstColor()),
				BlendFactor.valueOf(blend.srcAlpha()), BlendFactor.valueOf(blend.dstAlpha())
			));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	/** The one blend function all blending targets of a program's pipeline use. */
	private BlendFunction sharedBlend(String program, ColorTargetState base, int[] targets, String bufferPrefix) {
		PackDirectives.Blend programBlend = this.directives.blend(program, null);
		if (programBlend != null && programBlend.enabled()) return toBlendFunction(programBlend).orElse(null);
		for (int target : targets) {
			PackDirectives.Blend b = this.directives.blend(program, bufferPrefix + target);
			if (b != null && b.enabled() && !b.equals(programBlend)) {
				Optional<BlendFunction> f = toBlendFunction(b);
				if (f.isPresent()) return f.get();
			}
		}
		if (programBlend != null) return null;
		return base == null ? null : base.blendFunction().orElse(null);
	}

	/** The host pipeline with its own shaders, drawing colour into the first target of the phase only: colortex0, as a rule. */
	private CompletableFuture<CompiledRenderPipeline.Pending> startPassthrough(PipelineInfo info, Phase phase) {
		RenderPipeline source = info.source;
		List<ColorTargetState> sourceStates = source.getColorTargetStates();
		ColorTargetState base = sourceStates.isEmpty() ? null : sourceStates.get(0);

		int[] targets = this.layouts[phase.ordinal()].targets;
		ColorTargetState[] states = new ColorTargetState[targets.length];
		for (int slot = 0; slot < states.length; slot++) {
			GpuFormat format = this.settings.format[targets[slot]];
			states[slot] = slot == 0 && base != null
				? new ColorTargetState(DeviceFeatures.blendable(format) ? base.blendFunction() : Optional.empty(), format, base.writeMask())
				: masked(format);
		}

		RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
			pipelineId("host", source.getLocation().getPath()),
			source.getShaders(),
			source.getShaderDefines(),
			source.getBindGroupLayouts(),
			states,
			source.getDepthStencilState(),
			source.getPolygonMode(),
			source.isCull(),
			vertexFormats(source),
			source.getPrimitiveTopology(),
			source.pushConstantSize(),
			source.getSortKey()
		);
		return startCompile(pipeline, info.shaderSource);
	}

	/** A pipeline that matches the geometry targets and draws nothing; the last resort when all else fails. */
	CompiledRenderPipeline fallbackPipeline(RenderPipeline source, Phase phase) {
		return this.nullVariant(source, phase).pipeline;
	}

	/**
	 * A pipeline that draws nothing, in place of one the pack has no program for. It takes the same push constants
	 * as the pipeline it stands in for: whoever draws with that one pushes them, and may only where they are declared.
	 */
	private Variant nullVariant(RenderPipeline source, Phase phase) {
		boolean shadow = phase == Phase.SHADOW;
		Layout layout = this.layouts[phase.ordinal()];
		PrimitiveTopology t = source.getPrimitiveTopology();
		int pushConstantSize = source.pushConstantSize();
		long key = (long) pushConstantSize << 8 | t.ordinal();
		return (shadow ? this.shadowNullVariants : layout.nullVariants).computeIfAbsent(key, k -> {
			int[] targets = shadow ? this.shadowColorTargets : layout.targets;
			ColorTargetState[] states = new ColorTargetState[targets.length];
			for (int slot = 0; slot < states.length; slot++) {
				states[slot] = masked(shadow ? this.shadowSettings.colorFormat[targets[slot]] : this.settings.format[targets[slot]]);
			}
			RenderPipeline pipeline = RenderPipelineInvoker.reshader$create(
				pipelineId(shadow ? "shadow_null" : "null", t.name()),
				Map.of(ShaderType.VERTEX, GeneratedSource.ID, ShaderType.FRAGMENT, GeneratedSource.ID),
				ShaderDefines.EMPTY,
				List.of(),
				states,
				null,
				PolygonMode.FILL,
				false,
				new VertexFormat[16],
				t,
				pushConstantSize,
				0
			);
			CompiledRenderPipeline compiled = compile(pipeline, new GeneratedSource(NULL_VERTEX, NULL_FRAGMENT));
			if (compiled == null) throw new IllegalStateException("ReShader fallback pipeline failed to compile");
			return new Variant(compiled, 0L, false);
		});
	}

	// ------------------------------------------------------------------------------------------
	// Bindings
	// ------------------------------------------------------------------------------------------

	private long bindingBit(String name) {
		Integer bit = this.bindingBits.get(name);
		if (bit == null) {
			bit = Math.min(63, this.bindingBits.size());
			this.bindingBits.put(name, bit);
		}
		return 1L << bit;
	}

	/** Binds the uniforms a geometry variant needs that the game itself does not provide. */
	void bindForGeometry(RenderPass pass, PassContext context, long needed) {
		long missing = needed & ~context.bound;
		if (missing == 0L) return;
		context.bound |= needed & ~(1L << 63);

		for (Map.Entry<String, Integer> e : this.bindingBits.entrySet()) {
			if ((missing & (1L << e.getValue())) == 0L) continue;
			String name = e.getKey();
			if (name.equals(BuiltinUniforms.BLOCK_NAME)) {
				pass.setUniform(name, this.uniforms.buffer());
			} else if (name.equals(CustomUniforms.BLOCK_NAME)) {
				pass.setUniform(name, this.customBuffer);
			} else {
				this.bindSampler(pass, name, context.phase == Phase.SHADOW ? Stage.SHADOW : Stage.GBUFFERS, this.layouts[context.phase.ordinal()]);
			}
		}
	}

	/**
	 * @param geometry what the geometry pass the sampler is bound for draws into; null for any other pass
	 */
	private void bindSampler(RenderPass pass, String name, Stage stage, Layout geometry) {
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);

		// A pack's own texture stands in for a colour target only until a fullscreen pass has drawn to that target.
		int colortex = colortexIndex(name);
		boolean drawn = colortex >= 0 && (this.passWritten >> colortex & 1) != 0;
		if (name.startsWith(ShaderTranslator.VOLUME_PREFIX)) {
			// an atlas of slices, which the shader finds its own way around in
			DefaultTextures.PackTexture volume = this.packTexture(stage, name.substring(ShaderTranslator.VOLUME_PREFIX.length()), true);
			pass.setUniform(name, volume != null ? volume.view() : this.textures.white, linear);
			return;
		}
		DefaultTextures.PackTexture custom = this.packTexture(stage, name, false);
		if (custom != null && !drawn) {
			AbstractTexture game = custom.gameTexture();
			if (game != null) {
				// one of the game's own textures, read the way the game reads it
				GpuSampler own = game.getSampler();
				pass.setUniform(name, game.getTextureView(), own != null ? own : RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
				return;
			}
			FilterMode filter = custom.blur() ? FilterMode.LINEAR : FilterMode.NEAREST;
			pass.setUniform(name, custom.view(), custom.clamp() ? RenderSystem.getSamplerCache().getClampToEdge(filter) : RenderSystem.getSamplerCache().getRepeat(filter));
			return;
		}

		if (colortex >= 0) {
			// A target attached to the running geometry pass cannot be sampled; read its other half instead.
			boolean attached = geometry != null && geometry.slot[colortex] >= 0;
			if ((this.mipSampled >> colortex & 1) != 0 && !attached) {
				pass.setUniform(name, this.targets.mipped(colortex), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true));
				return;
			}
			pass.setUniform(name, attached ? this.targets.alternate(colortex) : this.targets.current(colortex), linear);
			return;
		}

		// The shadow map cannot be read while it is being drawn.
		ShadowTargets shadow = stage == Stage.SHADOW || !this.shadowsRendered ? null : this.shadowTargets;
		switch (name) {
			// The comparing samplers of a pack are worked out in its programs, from the same depth: so the names
			// packs give the ones they compare through, next to the ones they read plainly, lead to the same textures.
			case "shadowtex0", "shadowtex0HW" -> pass.setUniform(name, shadow != null ? shadow.depthView : this.textures.white, nearest);
			case "shadowtex1", "shadowtex1HW" -> pass.setUniform(name, shadow == null ? this.textures.white : this.copiesShadowDepth ? shadow.depthOpaqueView : shadow.depthView, nearest);
			case "shadowcolor0", "shadowcolor1" -> {
				int index = name.charAt(name.length() - 1) - '0';
				int slot = this.shadowSlot[index];
				if (shadow != null && slot >= 0) {
					pass.setUniform(name, shadow.colorView[slot], this.shadowSettings.colorNearest[index] ? nearest : linear);
				} else {
					pass.setUniform(name, this.textures.white, nearest);
				}
			}
			case "depthtex0" -> pass.setUniform(name, stage == Stage.COMPOSITE ? this.fullDepth() : this.solidDepth(), nearest);
			case "depthtex1" -> pass.setUniform(name, this.solidDepth(), nearest);
			case "depthtex2" -> pass.setUniform(name, this.depthWithoutHands ? this.targets.depthNoHand() : this.solidDepth(), nearest);
			case "noisetex" -> pass.setUniform(name, this.textures.noise(this.noiseResolution), RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
			case "reshaderMirror" -> {
				GpuTextureView mirror = ScoriaCompat.mirror();
				pass.setUniform(name, mirror != null ? mirror : this.textures.black, linear);
			}
			case "rs_normals" -> pass.setUniform(name, this.textures.flatNormal, nearest);
			case "rs_specular" -> pass.setUniform(name, this.textures.black, nearest);
			default -> pass.setUniform(name, this.textures.white, nearest);
		}
	}

	/** The copy of the solid world's depth. Should a reader turn up that was not foreseen, the copy is made from the next frame on. */
	private GpuTextureView solidDepth() {
		this.readsSolidDepth = true;
		return this.targets.depthPre();
	}

	private GpuTextureView fullDepth() {
		this.readsFullDepth = true;
		return this.targets.depthFull();
	}

	/** The texture of its own a pack has a sampler of a stage read - one of three dimensions or one of fewer - or null. */
	private DefaultTextures.PackTexture packTexture(Stage stage, String name, boolean volume) {
		if (this.customTexturePaths.isEmpty()) return null;
		// Asked for every sampler of every pass of every frame, and the answer never changes.
		Map<String, Optional<DefaultTextures.PackTexture>> known = this.packTextures[stage.ordinal() * 2 + (volume ? 1 : 0)];
		if (known == null) known = this.packTextures[stage.ordinal() * 2 + (volume ? 1 : 0)] = new HashMap<>();
		Optional<DefaultTextures.PackTexture> texture = known.get(name);
		if (texture == null) {
			texture = Optional.ofNullable(this.findPackTexture(stage, name, volume));
			known.put(name, texture);
		}
		return texture.orElse(null);
	}

	@SuppressWarnings("unchecked")
	private final Map<String, Optional<DefaultTextures.PackTexture>>[] packTextures = new Map[Stage.values().length * 2];

	private DefaultTextures.PackTexture findPackTexture(Stage stage, String name, boolean volume) {
		String legacy = legacyName(name);
		String directive = null;
		for (String suffix : volume ? new String[]{"#3"} : new String[]{"#2", "#1", ""}) {
			directive = this.customTexturePaths.get(stage.key + "." + name + suffix);
			if (directive == null) directive = this.customTexturePaths.get(stage.key + "." + legacy + suffix);
			if (directive != null) break;
		}
		if (directive == null) directive = this.customTexturePaths.get("custom." + name);
		if (directive == null && !volume && name.equals("noisetex")) directive = this.customTexturePaths.get("noise");
		DefaultTextures.PackTexture texture = directive == null ? null : this.textures.loadedPackTexture(directive);
		return texture != null && texture.volume() == volume ? texture : null;
	}

	/** How the texture of three dimensions that a sampler reads is laid out, for the translator. */
	private ShaderTranslator.Volume volume(Stage stage, String name) {
		DefaultTextures.PackTexture texture = this.packTexture(stage, name, true);
		if (texture == null) return null;
		return new ShaderTranslator.Volume(texture.width(), texture.height(), texture.depth(), RawPixels.columns(texture.depth()), texture.blur(), texture.clamp());
	}

	private static String legacyName(String name) {
		return switch (name) {
			case "colortex0" -> "gcolor";
			case "colortex1" -> "gdepth";
			case "colortex2" -> "gnormal";
			case "colortex3" -> "composite";
			case "colortex4" -> "gaux1";
			case "colortex5" -> "gaux2";
			case "colortex6" -> "gaux3";
			case "colortex7" -> "gaux4";
			default -> name;
		};
	}

	// ------------------------------------------------------------------------------------------
	// Per-frame work
	// ------------------------------------------------------------------------------------------

	void beginFrame(GameRenderer gameRenderer, Matrix4f projection, int width, int height) {
		// One a frame: translating a program takes a good part of a frame's time.
		this.warmUpNext();
		if (this.targets == null || this.targets.width != width || this.targets.height != height) {
			if (this.targets != null) this.targets.close();
			this.targets = new RenderTargets(width, height, this.settings);
		}

		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		for (int i = 0; i < TargetSettings.COUNT; i++) {
			if (this.usedTargets[i]) this.targets.current(i);
			if (this.flippedTargets[i]) this.targets.alternate(i);
		}
		if (this.readsSolidDepth) this.targets.depthPre();
		if (this.readsFullDepth) this.targets.depthFull();
		if (this.depthWithoutHands) this.targets.depthNoHand();
		this.targets.clearFresh(encoder);

		this.shadowsRendered = false;
		this.passWritten = 0;
		if (this.centerDepth != null) this.uniforms.centerDepth = this.centerDepth.depth();
		this.uniforms.update(gameRenderer, projection, width, height);
		if (this.custom != null) {
			this.custom.update(this.uniforms.frameTime, this.customData);
			this.customData.position(0).limit(this.custom.block().byteSize());
			encoder.writeToBuffer(this.customBuffer.slice(), this.customData);
		}

		for (int i = 0; i < TargetSettings.COUNT; i++) {
			if (!this.usedTargets[i] || !this.settings.clear[i] || TargetSettings.isInteger(this.settings.format[i])) continue;
			encoder.clearColorTexture(this.targets.current(i).texture(), this.settings.clearColor(i, this.uniforms.fogColor));
		}
	}

	/** The colour attachments of a geometry pass, in slot order. */
	GpuTextureView[] geometryAttachments(Phase phase) {
		int[] targets = this.layouts[phase.ordinal()].targets;
		GpuTextureView[] views = new GpuTextureView[targets.length];
		for (int slot = 0; slot < views.length; slot++) views[slot] = this.targets.current(targets[slot]);
		return views;
	}

	/** Whether the first colour attachment of a geometry pass is the one the game's own background belongs in. */
	boolean geometryStartsWithScene(Phase phase) {
		return this.layouts[phase.ordinal()].targets[0] == 0;
	}

	private void convertDepth(GpuTextureView sceneDepth, GpuTextureView destination) {
		RenderPassDescriptor descriptor = RenderPassDescriptor.builder(() -> "ReShader depth copy").withColorAttachment(destination).build();
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(descriptor)) {
			pass.setPipeline(this.depthConvert);
			pass.setUniform("rs_source", sceneDepth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
	}

	/**
	 * Draws the world from the light's point of view. Called once per frame before any geometry is
	 * drawn into the colour targets, with no render pass open.
	 */
	void renderShadows(ShadowScene scene) {
		ShadowSettings settings = this.shadowSettings;
		if (settings == null) return;
		if (this.shadowTargets == null) this.shadowTargets = new ShadowTargets(settings, this.shadowColorTargets, this.shadowAlternates);
		ShadowTargets shadow = this.shadowTargets;
		long started = Profile.start();

		Frustum frustum = new Frustum(this.uniforms.shadowModelView, this.uniforms.shadowProjection);
		frustum.prepare(this.uniforms.cameraPos.x, this.uniforms.cameraPos.y, this.uniforms.cameraPos.z);
		double maxDistance = settings.renderDistanceMul > 0.0f ? settings.distance * settings.renderDistanceMul : Double.MAX_VALUE;

		Matrix4f shadowView = this.uniforms.shadowModelView;
		ShadowCuller culler = this.shadowCuller;
		culler.reset(this.uniforms.shadowProjection.mul(shadowView, this.cullMatrix), maxDistance);
		if (this.shadowCulling != CULL_DISTANCE && ShadowCuller.viewCulling) {
			// The light is where the shadow map's view looks from: along its positive z axis.
			culler.limitToView(this.uniforms.projection.mul(this.uniforms.modelView, this.cullMatrix), shadowView.m02(), shadowView.m12(), shadowView.m22());
			if (this.shadowCulling == CULL_SAFE_ZONE) {
				culler.setSafeZone(settings.voxelDistance * (settings.renderDistanceMul > 0.0f ? settings.renderDistanceMul : 1.0f));
			}
		}

		this.shadowFrustum = frustum;
		this.shadowCullerReady = true;
		boolean terrain = this.directives.flag("shadowTerrain", true);
		boolean translucent = this.directives.flag("shadowTranslucent", true);
		boolean entities = this.shadowEntityMode() != ShadowCasters.NONE;
		if (terrain) {
			scene.reshader$prepareShadowTerrain(frustum, culler, this.uniforms.viewRotation, this.drawsSunlessTerrain());
			this.shadowSectionCount = scene.reshader$shadowSectionCount();
		} else {
			this.shadowSectionCount = 0;
		}
		boolean distant = terrain && ScoriaCompat.prepareShadows(this.uniforms.shadowProjection.mul(shadowView, this.cullMatrix), (float) Math.min(maxDistance, settings.distance * 2.0));
		Profile.end(Profile.SHADOW_PREPARE, started);
		long rest = Profile.start();
		long terrainTime = 0L;
		long featureTime = 0L;

		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

		RenderPassDescriptor.Builder opaque = RenderPassDescriptor.builder(() -> "ReShader shadow");
		for (int slot = 0; slot < shadow.colorView.length; slot++) {
			int index = this.shadowColorTargets[slot];
			opaque.withColorAttachment(shadow.colorView[slot], settings.colorClear[index] ? Optional.of(settings.colorClearColor[index]) : Optional.empty());
		}
		opaque.withDepthAttachment(shadow.depthView, OptionalDouble.of(1.0));
		try (RenderPass pass = encoder.createRenderPass(opaque.build())) {
			if (pass instanceof PassExt ext) ext.reshader$setContext(new PassContext(Phase.SHADOW, this));
			RenderSystem.bindDefaultUniforms(pass);
			started = Profile.start();
			if (terrain) scene.reshader$drawShadowTerrain(pass, false);
			if (distant) ScoriaCompat.drawShadows(pass);
			long between = Profile.start();
			if (entities) scene.reshader$drawShadowFeatures(pass, false);
			terrainTime += between - started;
			featureTime += Profile.start() - between;
		}

		// shadowtex1 is the shadow map without translucent geometry.
		if (this.copiesShadowDepth) encoder.copyTextureToTexture(shadow.depth, shadow.depthOpaque, 0, 0, 0, 0, 0, shadow.resolution, shadow.resolution);

		if (translucent) {
			RenderPassDescriptor.Builder blended = RenderPassDescriptor.builder(() -> "ReShader shadow (translucent)");
			for (GpuTextureView view : shadow.colorView) blended.withColorAttachment(view);
			blended.withDepthAttachment(shadow.depthView);
			try (RenderPass pass = encoder.createRenderPass(blended.build())) {
				if (pass instanceof PassExt ext) ext.reshader$setContext(new PassContext(Phase.SHADOW, this));
				RenderSystem.bindDefaultUniforms(pass);
				started = Profile.start();
				if (terrain) scene.reshader$drawShadowTerrain(pass, true);
				// Without it the bed of distant water lies in plain sunlight, where packs colour the light below water.
				if (distant && ScoriaCompat.drawShadowsOfFluids(pass)) RenderSystem.bindDefaultUniforms(pass);
				long between = Profile.start();
				if (entities) scene.reshader$drawShadowFeatures(pass, true);
				terrainTime += between - started;
				featureTime += Profile.start() - between;
			}
		}

		this.shadowsRendered = true;
		this.runShadowcomp(encoder, shadow);
		if (Profile.ON) {
			long now = Profile.start();
			Profile.end(Profile.SHADOW_TERRAIN, now - terrainTime);
			Profile.end(Profile.SHADOW_FEATURES, now - featureTime);
			Profile.end(Profile.SHADOW_REST, rest + terrainTime + featureTime);
		}
	}

	/** Runs the pack's programs that work on the finished shadow map. */
	private void runShadowcomp(CommandEncoder encoder, ShadowTargets shadow) {
		for (FullscreenPass p : this.shadowcomp) {
			RenderPassDescriptor.Builder descriptor = RenderPassDescriptor.builder(() -> "ReShader " + p.name);
			for (int target : p.targets) descriptor.withColorAttachment(shadow.alternateView[this.shadowSlot[target]]);
			try (RenderPass pass = encoder.createRenderPass(descriptor.build())) {
				if (p.scale != null) {
					int size = shadow.resolution;
					pass.enableScissor(
						Math.round(p.scale.offsetX() * size), Math.round(p.scale.offsetY() * size),
						Math.max(1, Math.round(p.scale.scale() * size)), Math.max(1, Math.round(p.scale.scale() * size))
					);
				}
				this.draw(pass, p, Stage.SHADOWCOMP);
			}
			for (int target : p.flipped) shadow.flip(this.shadowSlot[target]);
		}
	}

	boolean hasShadowPass() {
		return this.shadowSettings != null;
	}

	/** Which entities the pack wants in its shadow map (shadowEntities, shadowPlayer). */
	int shadowEntityMode() {
		if (this.shadowSettings == null) return ShadowCasters.NONE;
		if (this.directives.flag("shadowEntities", true)) return ShadowCasters.ALL;
		return this.directives.flag("shadowPlayer", false) ? ShadowCasters.PLAYER : ShadowCasters.NONE;
	}

	/** The volume the last shadow map covered, or null before the first one. */
	Frustum shadowFrustum() {
		return this.shadowFrustum;
	}

	/** Tells which boxes the last shadow map had use for, or null before the first one. */
	ShadowCuller shadowCuller() {
		return this.shadowCullerReady ? this.shadowCuller : null;
	}

	/** How many chunk sections went into the last shadow map. */
	int shadowSectionCount() {
		return this.shadowSectionCount;
	}

	/**
	 * What the pack lets the shadow pass leave out ({@code shadow.culling}). A pack that says
	 * nothing gets the most that is safe for it: one that records the blocks around the player
	 * while drawing the shadow map needs them all, whichever way the camera faces.
	 */
	private int shadowCullingMode() {
		String value = this.directives.value("shadow.culling", "").toLowerCase(Locale.ROOT);
		switch (value) {
			case "true":
				return CULL_VIEW;
			case "false":
				return CULL_DISTANCE;
			case "reversed":
			case "safe_zone":
				return CULL_SAFE_ZONE;
			case "":
				break;
			default:
				this.warnOnce("Unknown shadow.culling value '" + value + "'");
		}

		String folder = this.dimensionFolder == null || this.dimensionFolder.isEmpty() ? "" : this.dimensionFolder + "/";
		if (this.pack.source().exists(folder + "shadow.gsh")) return CULL_DISTANCE;
		ProgramSource shadow = this.programs.getOrDefault(ProgramId.SHADOW, Optional.empty()).orElse(null);
		if (shadow != null) {
			try {
				String vertex = shadow.vertex();
				if (vertex != null && IMAGE_WRITE.matcher(vertex).find()) return CULL_DISTANCE;
				if (IMAGE_WRITE.matcher(shadow.fragment()).find()) return CULL_DISTANCE;
			} catch (RuntimeException e) {
				// The program does not preprocess; that is reported where it is compiled.
			}
		}
		return CULL_VIEW;
	}

	/** Diagnostics: draw everything into the shadow map, whatever the pack allows to be left out. */
	private static final boolean SUNLESS = Boolean.getBoolean("reshader.shadow.sunless");

	/**
	 * Whether terrain goes into the shadow map that no light from the sky falls on. Only a pack that says it takes
	 * the sun from such places itself does without ({@code reshader.shadowSunlessTerrain=false}), only where there
	 * is a sky, and not when it looks at the blocks around the player in the shadow pass.
	 */
	private boolean drawsSunlessTerrain() {
		if (SUNLESS || this.shadowCulling != CULL_VIEW || this.directives.flag("reshader.shadowSunlessTerrain", true)) return true;
		ClientLevel level = Minecraft.getInstance().level;
		return level == null || !level.dimensionType().hasSkyLight();
	}

	/** How far from the camera entities are still drawn into the shadow map. */
	double shadowEntityDistance() {
		ShadowSettings settings = this.shadowSettings;
		return settings == null ? 0.0 : settings.distance * settings.entityDistanceMul;
	}

	private Frustum shadowFrustum;

	private static final int CULL_DISTANCE = 0;
	private static final int CULL_VIEW = 1;
	private static final int CULL_SAFE_ZONE = 2;


	private static final Pattern IMAGE_WRITE = Pattern.compile("\\bimage(Store|Atomic\\w+)\\s*\\(");

	private final ShadowCuller shadowCuller = new ShadowCuller();
	private final Matrix4f cullMatrix = new Matrix4f();
	private int shadowCulling = CULL_VIEW;
	private boolean shadowCullerReady;
	private int shadowSectionCount;

	/** Diagnostic views beyond the colour targets: 100/101 show shadowtex0/1, 102/103 shadowcolor0/1. */
	private GpuTextureView debugShadowView(int show) {
		ShadowTargets shadow = this.shadowsRendered ? this.shadowTargets : null;
		if (shadow == null) return null;
		return switch (show) {
			case 100 -> shadow.depthView;
			case 101 -> this.copiesShadowDepth ? shadow.depthOpaqueView : shadow.depthView;
			case 102, 103 -> this.shadowSlot[show - 102] >= 0 ? shadow.colorView[this.shadowSlot[show - 102]] : null;
			default -> null;
		};
	}

	private boolean debugStopped;

	private void run(List<FullscreenPass> passes, Stage stage) {
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		String stopAfter = ShaderRenderer.debugStopAfter;
		for (FullscreenPass p : passes) {
			if (this.debugStopped) return;
			if (p.name.equals(stopAfter)) this.debugStopped = true;
			this.prepareMipmaps(encoder, p);
			RenderPassDescriptor.Builder descriptor = RenderPassDescriptor.builder(() -> "ReShader " + p.name);
			if (!this.sameSize(p)) continue;
			for (int target : p.targets) descriptor.withColorAttachment(this.targets.alternate(target));
			try (RenderPass pass = encoder.createRenderPass(descriptor.build())) {
				if (p.scale != null && p.targets.length > 0) {
					int width = this.targets.width(p.targets[0]);
					int height = this.targets.height(p.targets[0]);
					pass.enableScissor(
						Math.round(p.scale.offsetX() * width), Math.round(p.scale.offsetY() * height),
						Math.max(1, Math.round(p.scale.scale() * width)), Math.max(1, Math.round(p.scale.scale() * height))
					);
				}
				this.draw(pass, p, stage);
			}
			this.mipSampled = 0;
			for (int target : p.flipped) this.targets.flip(target);
			for (int target : p.targets) this.passWritten |= 1 << target;
		}
	}

	/** Whether the targets a program draws to are all of one size, as they have to be. */
	private boolean sameSize(FullscreenPass p) {
		for (int i = 1; i < p.targets.length; i++) {
			if (this.targets.width(p.targets[i]) != this.targets.width(p.targets[0]) || this.targets.height(p.targets[i]) != this.targets.height(p.targets[0])) {
				this.warnOnce("Program " + p.name + " draws to targets of different sizes; skipping it");
				return false;
			}
		}
		return true;
	}

	/** Fills in the mip levels of the targets a pass is about to read them from. */
	private void prepareMipmaps(CommandEncoder encoder, FullscreenPass p) {
		this.mipSampled = 0;
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

		for (int target : p.mipTargets) {
			int levels = this.targets.levels(target);
			CompiledRenderPipeline pipeline = this.mipPipelines.get(this.settings.format[target]);
			if (levels == 1 || pipeline == null) continue;
			this.mipSampled |= 1 << target;

			for (int level = 1; level < levels; level++) {
				GpuTextureView destination = this.targets.level(target, level);
				RenderPassDescriptor descriptor = RenderPassDescriptor.builder(() -> "ReShader mipmap").withColorAttachment(destination).build();
				try (RenderPass pass = encoder.createRenderPass(descriptor)) {
					pass.setPipeline(pipeline);
					pass.setUniform("rs_source", this.targets.level(target, level - 1), linear);
					pass.draw(3, 1, 0, 0);
				}
			}
		}
	}

	private void draw(RenderPass pass, FullscreenPass p, Stage stage) {
		pass.setPipeline(p.pipeline);
		if (p.usesFrameBlock) pass.setUniform(BuiltinUniforms.BLOCK_NAME, this.uniforms.buffer());
		if (p.usesCustomBlock) pass.setUniform(CustomUniforms.BLOCK_NAME, this.customBuffer);
		for (String sampler : p.samplers) this.bindSampler(pass, sampler, stage, null);
		pass.draw(FullscreenAdapter.VERTICES, 1, 0, 0);
	}

	/** Whether the pack draws into the colour targets before any geometry, so that they must not be cleared after that. */
	boolean hasPrepare() {
		return !this.prepare.isEmpty() || !this.begin.isEmpty();
	}

	/** Runs first thing in a frame, before the shadow map is drawn. */
	void runBegin() {
		this.debugStopped = false;
		this.run(this.begin, Stage.BEGIN);
	}

	/** Runs after the shadow map is drawn and before the first geometry. */
	void runPrepare() {
		this.run(this.prepare, Stage.PREPARE);
	}

	/** Called with everything solid drawn but the hands, which come next. */
	void keepDepthWithoutHands(GpuTextureView sceneDepth) {
		if (this.depthWithoutHands) this.convertDepth(sceneDepth, this.targets.depthNoHand());
	}

	/** Runs between opaque and translucent geometry. */
	void runDeferred(GpuTextureView sceneDepth) {
		this.debugStopped |= ShaderRenderer.debugStopAfter.equals("gbuffers");
		if (this.readsSolidDepth) this.convertDepth(sceneDepth, this.targets.depthPre());
		if (this.centerDepth != null) this.centerDepth.read(this.targets.depthPre().texture());
		this.run(this.deferred, Stage.DEFERRED);
	}

	/** Runs after all geometry: composite passes, then the final pass into the game's own target. */
	void runFinal(GpuTextureView sceneDepth, GpuTextureView output) {
		if (this.readsFullDepth) this.convertDepth(sceneDepth, this.targets.depthFull());
		this.run(this.composite, Stage.COMPOSITE);

		if (this.finalPass != null) this.prepareMipmaps(RenderSystem.getDevice().createCommandEncoder(), this.finalPass);
		RenderPassDescriptor descriptor = RenderPassDescriptor.builder(() -> "ReShader final").withColorAttachment(output).build();
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(descriptor)) {
			int show = ShaderRenderer.debugShowTarget;
			boolean debug = show >= 0 && show < TargetSettings.COUNT && this.usedTargets[show];
			GpuTextureView shadowView = this.debugShadowView(show);
			if (shadowView != null) {
				pass.setPipeline(this.scaledBlit);
				pass.setUniform("rs_source", shadowView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
				pass.draw(3, 1, 0, 0);
			} else if (this.finalPass != null && !debug && !this.debugStopped) {
				this.draw(pass, this.finalPass, Stage.COMPOSITE);
			} else {
				pass.setPipeline(this.blit);
				pass.setUniform("rs_source", this.targets.current(debug ? show : 0), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
				pass.draw(3, 1, 0, 0);
			}
		}
		this.mipSampled = 0;
	}

	@Override
	public void close() {
		this.warmUp.clear();
		for (VariantTask task : this.unfinished) {
			if (task.compiling != null) discard(task.compiling);
		}
		this.unfinished.clear();
		KnownVariants.save();
		for (FullscreenPass p : this.begin) p.close();
		for (FullscreenPass p : this.shadowcomp) p.close();
		for (FullscreenPass p : this.prepare) p.close();
		for (FullscreenPass p : this.deferred) p.close();
		for (FullscreenPass p : this.composite) p.close();
		if (this.finalPass != null) this.finalPass.close();
		Set<Layout> closed = new HashSet<>();
		for (Layout layout : this.layouts) {
			if (layout == null || !closed.add(layout)) continue;
			for (Variant v : layout.nullVariants.values()) v.pipeline.close();
		}
		for (Variant v : this.shadowNullVariants.values()) v.pipeline.close();
		if (this.shadowTargets != null) this.shadowTargets.close();
		if (this.scaledBlit != null) this.scaledBlit.close();
		for (CompiledRenderPipeline pipeline : this.mipPipelines.values()) pipeline.close();
		if (this.depthConvert != null) this.depthConvert.close();
		if (this.blit != null) this.blit.close();
		if (this.targets != null) this.targets.close();
		if (this.centerDepth != null) this.centerDepth.close();
		this.textures.close();
		this.uniforms.close();
		if (this.customBuffer != null) this.customBuffer.close();
		if (this.customData != null) MemoryUtil.memFree(this.customData);
	}
}
