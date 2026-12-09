package dev.reshader.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Decides which pack program replaces a given host pipeline. The decision is based on the
 * pipeline's vertex shader (which identifies the kind of geometry and its inputs) rather than
 * on a fixed list of pipelines, so pipelines other mods derive from the vanilla snippets are
 * routed the same way as their vanilla counterparts.
 */
public final class ProgramMapping {
	public record Target(ProgramId program, int renderStage) {
	}

	// Indices into StandardDefines.RENDER_STAGES.
	private static final int STAGE_NONE = 0, STAGE_SKY = 1, STAGE_SUNSET = 2, STAGE_SUN = 4, STAGE_STARS = 6, STAGE_TERRAIN_SOLID = 8,
		STAGE_TERRAIN_CUTOUT = 10, STAGE_ENTITIES = 11, STAGE_BLOCK_ENTITIES = 12, STAGE_DESTROY = 13, STAGE_OUTLINE = 14, STAGE_DEBUG = 15,
		STAGE_HAND_SOLID = 16, STAGE_TERRAIN_TRANSLUCENT = 17, STAGE_PARTICLES = 19, STAGE_CLOUDS = 20, STAGE_RAIN_SNOW = 21,
		STAGE_WORLD_BORDER = 22, STAGE_HAND_TRANSLUCENT = 23;

	private ProgramMapping() {
	}

	private static boolean blends(RenderPipeline pipeline) {
		List<ColorTargetState> states = pipeline.getColorTargetStates();
		return !states.isEmpty() && states.get(0) != null && states.get(0).blendFunction().isPresent();
	}

	/** Whether a pipeline is one of Sodium's terrain pipelines, in the vertex layout ReShader knows how to unpack. */
	public static boolean isSodiumTerrain(RenderPipeline pipeline, Identifier vertex) {
		if (!vertex.getNamespace().equals("sodium") || !vertex.getPath().equals("blocks/block_layer_opaque")) return false;
		List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
		if (bindings.isEmpty() || bindings.get(0) == null) return false;
		VertexFormat format = bindings.get(0);
		return isElement(format, "a_Position", GpuFormat.RG32_UINT) && isElement(format, "a_Color", GpuFormat.RGBA8_UNORM)
			&& isElement(format, "a_TexCoord", GpuFormat.RG16_UINT) && isElement(format, "a_LightAndData", GpuFormat.RGBA8_UINT);
	}

	private static boolean isElement(VertexFormat format, String name, GpuFormat expected) {
		for (VertexFormatElement element : format.getElements()) {
			if (element.name().equals(name)) return element.format() == expected;
		}
		return false;
	}

	/** @return the program to use, or null when the pipeline should keep its own shaders */
	public static Target classify(RenderPipeline pipeline, Phase phase) {
		Identifier vertex = pipeline.getShaders().get(ShaderType.VERTEX);
		if (vertex == null) return null;

		String location = pipeline.getLocation().getPath();
		boolean translucent = blends(pipeline) && (location.contains("translucent") || phase == Phase.TRANSLUCENT);

		String shader;
		if (vertex.getNamespace().equals("minecraft")) {
			shader = vertex.getPath();
		} else if (isSodiumTerrain(pipeline, vertex)) {
			// Sodium draws the same layers as the game's terrain pipelines, under the same names.
			shader = "core/terrain";
		} else {
			return null;
		}

		if (phase == Phase.SHADOW) {
			// Only geometry that should cast shadows; everything else is left out of the shadow map.
			return switch (shader) {
				case "core/terrain" -> {
					if (location.contains("translucent")) yield new Target(ProgramId.SHADOW_WATER, STAGE_TERRAIN_TRANSLUCENT);
					if (location.contains("cutout")) yield new Target(ProgramId.SHADOW_CUTOUT, STAGE_TERRAIN_CUTOUT);
					yield new Target(ProgramId.SHADOW_SOLID, STAGE_TERRAIN_SOLID);
				}
				case "core/block" -> new Target(ProgramId.SHADOW_BLOCK, STAGE_BLOCK_ENTITIES);
				case "core/entity" -> pipeline.getShaderDefines().flags().contains("EMISSIVE") ? null : new Target(ProgramId.SHADOW_ENTITIES, STAGE_ENTITIES);
				case "core/item" -> new Target(ProgramId.SHADOW_ENTITIES, STAGE_ENTITIES);
				case "core/rendertype_lightning" -> new Target(ProgramId.SHADOW_LIGHTNING, STAGE_ENTITIES);
				default -> null;
			};
		}

		if (phase == Phase.HAND) {
			return switch (shader) {
				case "core/entity", "core/item", "core/block", "core/terrain", "core/particle", "core/rendertype_beacon_beam" ->
					translucent ? new Target(ProgramId.HAND_WATER, STAGE_HAND_TRANSLUCENT) : new Target(ProgramId.HAND, STAGE_HAND_SOLID);
				case "core/glint" -> new Target(ProgramId.ARMOR_GLINT, STAGE_HAND_SOLID);
				case "core/rendertype_lines" -> new Target(ProgramId.LINE, STAGE_HAND_SOLID);
				default -> null;
			};
		}

		switch (shader) {
			case "core/terrain":
				if (location.contains("translucent")) return new Target(ProgramId.WATER, STAGE_TERRAIN_TRANSLUCENT);
				if (location.contains("cutout")) return new Target(ProgramId.TERRAIN_CUTOUT, STAGE_TERRAIN_CUTOUT);
				return new Target(ProgramId.TERRAIN_SOLID, STAGE_TERRAIN_SOLID);
			case "core/block":
				return translucent ? new Target(ProgramId.BLOCK_TRANSLUCENT, STAGE_BLOCK_ENTITIES) : new Target(ProgramId.BLOCK, STAGE_BLOCK_ENTITIES);
			case "core/entity":
				if (pipeline.getShaderDefines().flags().contains("EMISSIVE")) return new Target(ProgramId.SPIDER_EYES, STAGE_ENTITIES);
				return translucent ? new Target(ProgramId.ENTITIES_TRANSLUCENT, STAGE_ENTITIES) : new Target(ProgramId.ENTITIES, STAGE_ENTITIES);
			case "core/item":
				return translucent ? new Target(ProgramId.ENTITIES_TRANSLUCENT, STAGE_ENTITIES) : new Target(ProgramId.ENTITIES, STAGE_ENTITIES);
			case "core/particle":
				if (location.contains("weather")) return new Target(ProgramId.WEATHER, STAGE_RAIN_SNOW);
				return translucent ? new Target(ProgramId.PARTICLES_TRANSLUCENT, STAGE_PARTICLES) : new Target(ProgramId.PARTICLES, STAGE_PARTICLES);
			case "core/sky":
				return new Target(ProgramId.SKY_BASIC, STAGE_SKY);
			case "core/stars":
				return new Target(ProgramId.SKY_BASIC, STAGE_STARS);
			case "core/rendertype_lines":
				return new Target(ProgramId.LINE, phase == Phase.OTHER ? STAGE_DEBUG : STAGE_OUTLINE);
			case "core/rendertype_beacon_beam":
				return new Target(ProgramId.BEACON_BEAM, STAGE_BLOCK_ENTITIES);
			case "core/rendertype_lightning":
				return new Target(ProgramId.LIGHTNING, STAGE_ENTITIES);
			case "core/rendertype_crumbling":
				return new Target(ProgramId.DAMAGED_BLOCK, STAGE_DESTROY);
			case "core/glint":
				return new Target(ProgramId.ARMOR_GLINT, STAGE_ENTITIES);
			case "core/rendertype_leash":
				return new Target(ProgramId.BASIC, STAGE_ENTITIES);
			case "core/world_border":
				return new Target(ProgramId.TEXTURED, STAGE_WORLD_BORDER);
			case "core/position_tex":
			case "core/position_tex_color":
				if (phase == Phase.SKY) return new Target(ProgramId.SKY_TEXTURED, shader.equals("core/position_tex") ? STAGE_SUN : STAGE_SKY);
				return new Target(ProgramId.TEXTURED, STAGE_NONE);
			case "core/position_color":
				if (phase == Phase.SKY) return new Target(ProgramId.SKY_BASIC, STAGE_SUNSET);
				return new Target(ProgramId.BASIC, phase == Phase.OTHER ? STAGE_DEBUG : STAGE_NONE);
			case "core/position":
				return new Target(phase == Phase.SKY ? ProgramId.SKY_BASIC : ProgramId.BASIC, phase == Phase.SKY ? STAGE_SKY : STAGE_NONE);
			default:
				return null;
		}
	}
}
