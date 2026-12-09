package dev.reshader;

import dev.reshader.glsl.ShaderTranslator;
import dev.reshader.glsl.ShadercTool;
import dev.reshader.glsl.VertexAdapter;
import dev.reshader.glsl.adapter.FullscreenAdapter;
import dev.reshader.glsl.adapter.HostAdapter;
import dev.reshader.pack.PackSource;
import dev.reshader.pack.ProgramSource;
import dev.reshader.pack.ShaderPack;
import dev.reshader.pack.StandardDefines;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Translates every program of a pack and compiles the result to SPIR-V. */
public final class PackCompileHarness {
	public record Failure(String program, String stage, String message, String source) {
	}

	private static final String[] FULLSCREEN = {
		"prepare", "deferred", "composite", "final"
	};

	private static final String[] GBUFFERS = {
		"shadow", "gbuffers_basic", "gbuffers_line", "gbuffers_textured", "gbuffers_textured_lit", "gbuffers_skybasic",
		"gbuffers_skytextured", "gbuffers_clouds", "gbuffers_terrain", "gbuffers_terrain_solid", "gbuffers_terrain_cutout",
		"gbuffers_damagedblock", "gbuffers_block", "gbuffers_block_translucent", "gbuffers_beaconbeam", "gbuffers_entities",
		"gbuffers_entities_glowing", "gbuffers_entities_translucent", "gbuffers_armor_glint", "gbuffers_spidereyes",
		"gbuffers_hand", "gbuffers_hand_water", "gbuffers_weather", "gbuffers_water", "gbuffers_particles",
		"gbuffers_particles_translucent", "gbuffers_lightning"
	};

	private PackCompileHarness() {
	}

	public static Map<String, String> defines() {
		return StandardDefines.create("260300", "MC_OS_LINUX", "MC_GL_VENDOR_OTHER", "MC_GL_RENDERER_OTHER", 4);
	}

	static VertexAdapter adapterFor(String program) {
		HostAdapter.Config c = new HostAdapter.Config();
		switch (program) {
			case "shadow", "gbuffers_terrain", "gbuffers_terrain_solid", "gbuffers_terrain_cutout", "gbuffers_water" -> {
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
		return new HostAdapter(c);
	}

	public static List<Failure> compileAll(Path packPath, String dimension, Map<String, String> options, List<String> compiled) throws Exception {
		List<Failure> failures = new ArrayList<>();

		PackSource source = Files.isDirectory(packPath.resolve("shaders")) || !Files.isDirectory(packPath)
			? PackSource.open(packPath)
			: PackSource.ofShadersDirectory(packPath.getFileName().toString(), packPath);

		try (ShaderPack pack = new ShaderPack(source, options, defines())) {
			List<String> names = new ArrayList<>();
			for (String base : FULLSCREEN) {
				names.add(base);
				for (int i = 1; i < 100; i++) names.add(base + i);
			}
			int fullscreenCount = names.size();
			names.addAll(List.of(GBUFFERS));

			// A dimension id stands for whichever folder the pack assigns to it.
			String folder = dimension.contains(":") ? pack.dimensionFolder(dimension) : dimension;

			for (int n = 0; n < names.size(); n++) {
				String name = names.get(n);
				ProgramSource program = pack.program(folder, name);
				if (program == null) continue;

				boolean fullscreen = n < fullscreenCount;
				ShaderTranslator.Options opts = new ShaderTranslator.Options();
				opts.name = name;
				opts.adapter = fullscreen ? FullscreenAdapter.INSTANCE : adapterFor(name);
				opts.hasHostTextures = !fullscreen;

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
						failures.add(new Failure(name, "vertex", "missing vertex shader", ""));
						continue;
					}
					result = ShaderTranslator.translate(vertex, program.fragment(), opts);
				} catch (RuntimeException e) {
					failures.add(new Failure(name, "translate", String.valueOf(e.getMessage()), ""));
					continue;
				}

				String vErr = ShadercTool.validate(name + ".vsh", result.vertex, false);
				if (vErr != null) failures.add(new Failure(name, "vertex", vErr, result.vertex));
				String fErr = ShadercTool.validate(name + ".fsh", result.fragment, true);
				if (fErr != null) failures.add(new Failure(name, "fragment", fErr, result.fragment));
				if (vErr == null && fErr == null) compiled.add(name);
			}
		}

		return failures;
	}
}
