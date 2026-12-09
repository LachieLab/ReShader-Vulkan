package dev.reshader;

import dev.reshader.glsl.ShaderTranslator;
import dev.reshader.glsl.ShadercTool;
import dev.reshader.glsl.VertexAdapter;
import dev.reshader.glsl.adapter.FullscreenAdapter;
import dev.reshader.glsl.adapter.HostAdapter;
import dev.reshader.glsl.adapter.SodiumAdapter;
import dev.reshader.pack.PackSource;
import dev.reshader.pack.ProgramSource;
import dev.reshader.pack.ShaderPack;
import dev.reshader.pack.StandardDefines;
import dev.reshader.render.ProgramId;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates every program of a pack and compiles the result to SPIR-V. */
public final class PackCompileHarness {
	public record Failure(String program, String stage, String message, String source) {
	}

	private static final String[] FULLSCREEN = {
		"prepare", "deferred", "composite", "final"
	};

	/** What the game's renderer does not take: textures of other shapes than flat ones and cubes, and structs between the stages. */
	private static final Pattern UNSUPPORTED_SAMPLER = Pattern.compile("\\buniform\\s+([iu]?sampler(?:1D|3D|1DArray|2DArray|2DRect|Buffer|2DMS)\\w*)\\s+(\\w+)");
	private static final Pattern INTERFACE_VARIABLE = Pattern.compile("^layout\\(location = \\d+\\) (?:flat |noperspective )?(?:in|out) (\\w+) (\\w+)", Pattern.MULTILINE);
	private static final Set<String> INTERFACE_TYPES = Set.of(
		"float", "vec2", "vec3", "vec4", "int", "ivec2", "ivec3", "ivec4", "uint", "uvec2", "uvec3", "uvec4",
		"mat2", "mat3", "mat4", "mat2x2", "mat3x3", "mat4x4", "mat2x3", "mat2x4", "mat3x2", "mat3x4", "mat4x2", "mat4x3"
	);

	private PackCompileHarness() {
	}

	public static Map<String, String> defines() {
		return StandardDefines.create("260300", "MC_OS_LINUX", "MC_GL_VENDOR_OTHER", "MC_GL_RENDERER_OTHER", 4);
	}

	private static boolean isTerrain(String program) {
		return switch (program) {
			case "shadow", "shadow_solid", "shadow_cutout", "shadow_water", "gbuffers_terrain", "gbuffers_terrain_solid", "gbuffers_terrain_cutout", "gbuffers_water" -> true;
			default -> false;
		};
	}

	static VertexAdapter adapterFor(String program) {
		return adapterFor(program, false);
	}

	/** The adapter a program gets in the game; {@code sodium} for terrain as Sodium draws it. */
	static VertexAdapter adapterFor(String program, boolean sodium) {
		HostAdapter.Config c = new HostAdapter.Config();
		c.shadow = program.startsWith("shadow");
		c.alphaTestRef = 0.1f;
		if (sodium) {
			c.elements = Set.of("Normal", "rs_Entity", "rs_MidTexCoord", "rs_Tangent", "rs_MidBlock");
			c.transform = HostAdapter.Transform.SODIUM;
			c.albedoSampler = "u_BlockTex";
			c.lightmapSampler = "u_LightTex";
			c.sodiumFade = true;
			return new SodiumAdapter(c);
		}
		switch (program) {
			case "shadow", "shadow_solid", "shadow_cutout", "shadow_water", "gbuffers_terrain", "gbuffers_terrain_solid", "gbuffers_terrain_cutout", "gbuffers_water" -> {
				c.elements = Set.of("Position", "Color", "UV0", "UV2", "Normal", "rs_Entity", "rs_MidTexCoord", "rs_Tangent", "rs_MidBlock");
				c.transform = HostAdapter.Transform.TERRAIN_UBO;
			}
			case "gbuffers_basic", "gbuffers_line" -> {
				c.elements = Set.of("Position", "Color", "Normal", "LineWidth");
				c.lines = true;
			}
			case "gbuffers_skybasic" -> c.elements = Set.of("Position");
			case "gbuffers_skytextured", "gbuffers_armor_glint" -> c.elements = Set.of("Position", "UV0");
			case "gbuffers_textured", "gbuffers_textured_lit", "gbuffers_weather", "gbuffers_particles", "gbuffers_particles_translucent" ->
				c.elements = Set.of("Position", "UV0", "Color", "UV2");
			case "gbuffers_clouds", "gbuffers_lightning" -> c.elements = Set.of("Position", "Color");
			default -> {
				c.elements = Set.of("Position", "Color", "UV0", "UV1", "UV2", "Normal");
				c.overlay = true;
			}
		}
		// What is drawn without a texture or without the light map reads a white one in its place, as in the game.
		if (!c.elements.contains("UV0")) c.albedoSampler = "rs_white";
		if (!c.elements.contains("UV2")) c.lightmapSampler = "rs_white";
		return new HostAdapter(c);
	}

	private static PackSource sourceOf(Path packPath) throws Exception {
		return Files.isDirectory(packPath.resolve("shaders")) || !Files.isDirectory(packPath)
			? PackSource.open(packPath)
			: PackSource.ofShadersDirectory(packPath.getFileName().toString(), packPath);
	}

	/** The features a pack says it cannot do without and ReShader does not have; such a pack is not used at all. */
	public static Set<String> missingFeatures(Path packPath) throws Exception {
		try (ShaderPack pack = ShaderPack.open(sourceOf(packPath), Map.of(), defines())) {
			return pack.missingFeatures();
		}
	}

	public static List<Failure> compileAll(Path packPath, String dimension, Map<String, String> options, List<String> compiled) throws Exception {
		List<Failure> failures = new ArrayList<>();

		try (ShaderPack pack = ShaderPack.open(sourceOf(packPath), options, defines())) {
			List<String> names = new ArrayList<>();
			for (String base : FULLSCREEN) {
				names.add(base);
				for (int i = 1; i < 100; i++) names.add(base + i);
			}
			int fullscreenCount = names.size();
			for (ProgramId id : ProgramId.VALUES) names.add(id.fileName);

			// A dimension id stands for whichever folder the pack assigns to it.
			String folder = dimension.contains(":") ? pack.dimensionFolder(dimension) : dimension;

			for (int n = 0; n < names.size(); n++) {
				String name = names.get(n);
				ProgramSource program = pack.program(folder, name);
				if (program == null) continue;

				boolean fullscreen = n < fullscreenCount;
				boolean ok = compile(program, name, name, fullscreen ? FullscreenAdapter.INSTANCE : adapterFor(name), fullscreen, failures);
				// terrain is drawn by Sodium where that is installed, with inputs of its own
				if (!fullscreen && isTerrain(name)) ok &= compile(program, name, name + "@sodium", adapterFor(name, true), false, failures);
				if (ok) compiled.add(name);
			}
		}

		return failures;
	}

	private static boolean compile(ProgramSource program, String name, String label, VertexAdapter adapter, boolean fullscreen, List<Failure> failures) {
		ShaderTranslator.Options opts = new ShaderTranslator.Options();
		opts.name = name;
		opts.adapter = adapter;
		opts.hasHostTextures = !fullscreen;
		opts.shadowPass = name.startsWith("shadow");
		if (!fullscreen) opts.alphaTest = 0.1f;

		ShaderTranslator.Result result;
		try {
			int[] drawBuffers = program.drawBuffers();
			if (drawBuffers != null) opts.drawBuffers = drawBuffers;
			int[] buffers = opts.drawBuffers;
			opts.attachmentLocation = buffer -> {
				for (int i = 0; i < buffers.length; i++) {
					if (buffers[i] == buffer) return i;
				}
				return -1;
			};
			String vertex = program.vertex();
			if (vertex == null) {
				failures.add(new Failure(label, "vertex", "missing vertex shader", ""));
				return false;
			}
			result = ShaderTranslator.translate(vertex, program.fragment(), opts);
		} catch (RuntimeException e) {
			failures.add(new Failure(label, "translate", String.valueOf(e.getMessage()), ""));
			return false;
		}

		String vErr = ShadercTool.validate(name + ".vsh", result.vertex, false);
		if (vErr == null) vErr = rendererObjection(result.vertex);
		if (vErr != null) failures.add(new Failure(label, "vertex", vErr, result.vertex));
		String fErr = ShadercTool.validate(name + ".fsh", result.fragment, true);
		if (fErr == null) fErr = rendererObjection(result.fragment);
		if (fErr != null) failures.add(new Failure(label, "fragment", fErr, result.fragment));
		return vErr == null && fErr == null;
	}

	/** What the game's renderer would refuse in code that is valid GLSL, or null. */
	private static String rendererObjection(String source) {
		Matcher sampler = UNSUPPORTED_SAMPLER.matcher(source);
		while (sampler.find()) {
			// Sodium's own buffer of when each section appeared, which it binds itself.
			if (sampler.group(2).equals("u_SectionTimeInfo")) continue;
			return "the renderer has no textures for " + sampler.group(1) + " (" + sampler.group(2) + ")";
		}
		Matcher variable = INTERFACE_VARIABLE.matcher(source);
		while (variable.find()) {
			if (!INTERFACE_TYPES.contains(variable.group(1))) {
				return "the renderer passes no " + variable.group(1) + " between the stages (" + variable.group(2) + ")";
			}
		}
		return null;
	}
}
