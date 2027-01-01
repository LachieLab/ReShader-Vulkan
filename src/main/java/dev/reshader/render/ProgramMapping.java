package dev.reshader.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.reshader.compat.ScoriaCompat;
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
	static final int STAGE_NONE = 0, STAGE_SKY = 1, STAGE_SUNSET = 2, STAGE_SUN = 4, STAGE_STARS = 6, STAGE_TERRAIN_SOLID = 8,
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

	/** {@code -Dreshader.modHand.own=true}: what other mods draw in the hand with their own shaders keeps them, as before 0.1.33. */
	private static final boolean MOD_HAND_OWN = Boolean.getBoolean("reshader.modHand.own");

	/** Whether a pipeline with shaders of its own draws what a pack's hand program can: textured, coloured corners with a depth test. */
	private static boolean drawsLikeAHeldThing(RenderPipeline pipeline) {
		List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
		// What the draw is given as push constants a pack program has no place for.
		if (pipeline.getDepthStencilState() == null || pipeline.pushConstantSize() > 0 || bindings.isEmpty() || bindings.get(0) == null) return false;
		// One stream of corners, as the game's own things have; the list has a place for every stream there could be.
		for (int i = 1; i < bindings.size(); i++) {
			if (bindings.get(i) != null) return false;
		}
		return drawsLikeAHeldThing(bindings.get(0));
	}

	static boolean drawsLikeAHeldThing(VertexFormat format) {
		return format.contains("Position") && format.contains("UV0") && format.contains("Color");
	}

	/** Distant terrain of Scoria, which its interface for shader packs lets the pack draw. */
	static boolean isScoria(Identifier vertex) {
		return ScoriaCompat.isActive() && vertex != null && vertex.getNamespace().equals("scoria") && vertex.getPath().equals("core/lod");
	}

	private static boolean isWorldText(RenderPipeline pipeline) {
		// Single-channel glyph pages are expanded by the game's own text shader; those keep it.
		if (pipeline.getShaderDefines().flags().contains("IS_GRAYSCALE")) return false;
		List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
		return !bindings.isEmpty() && bindings.get(0) != null && bindings.get(0).contains("UV2") && bindings.get(0).contains("UV0");
	}

	private static boolean isElement(VertexFormat format, String name, GpuFormat expected) {
		for (VertexFormatElement element : format.getElements()) {
			if (element.name().equals(name)) return element.format() == expected;
		}
		return false;
	}

	private static int stageOf(ProgramId program, Phase phase) {
		return switch (program) {
			case TERRAIN, TERRAIN_SOLID, SHADOW_SOLID -> STAGE_TERRAIN_SOLID;
			case TERRAIN_CUTOUT, SHADOW_CUTOUT -> STAGE_TERRAIN_CUTOUT;
			case WATER, SHADOW_WATER -> STAGE_TERRAIN_TRANSLUCENT;
			case BLOCK, BLOCK_TRANSLUCENT, BEACON_BEAM, SHADOW_BLOCK -> STAGE_BLOCK_ENTITIES;
			case ENTITIES, ENTITIES_TRANSLUCENT, ENTITIES_GLOWING, SPIDER_EYES, LIGHTNING, ARMOR_GLINT, SHADOW_ENTITIES, SHADOW_LIGHTNING -> STAGE_ENTITIES;
			case PARTICLES, PARTICLES_TRANSLUCENT -> STAGE_PARTICLES;
			case WEATHER -> STAGE_RAIN_SNOW;
			case CLOUDS -> STAGE_CLOUDS;
			case SKY_BASIC, SKY_TEXTURED -> STAGE_SKY;
			case DAMAGED_BLOCK -> STAGE_DESTROY;
			case HAND -> STAGE_HAND_SOLID;
			case HAND_WATER -> STAGE_HAND_TRANSLUCENT;
			case LINE -> phase == Phase.OTHER ? STAGE_DEBUG : STAGE_OUTLINE;
			default -> STAGE_NONE;
		};
	}

	/** The program for a pipeline another mod assigned explicitly. */
	private static Target assigned(RenderPipeline pipeline, Phase phase, ProgramId main, ProgramId shadow) {
		if (phase == Phase.SHADOW) {
			if (shadow == null && main != null) {
				// Solid things cast shadows by default; effects (particles, overlays, sky) do not.
				shadow = switch (main) {
					case TERRAIN, TERRAIN_SOLID -> ProgramId.SHADOW_SOLID;
					case TERRAIN_CUTOUT -> ProgramId.SHADOW_CUTOUT;
					case WATER -> ProgramId.SHADOW_WATER;
					case BLOCK, BLOCK_TRANSLUCENT -> ProgramId.SHADOW_BLOCK;
					case ENTITIES, ENTITIES_TRANSLUCENT -> ProgramId.SHADOW_ENTITIES;
					default -> null;
				};
			}
			return shadow == null ? null : new Target(shadow, stageOf(shadow, phase));
		}
		if (main == null) return null;
		if (phase == Phase.HAND || phase == Phase.HAND_TRANSLUCENT) {
			// Whatever is drawn as part of a hand belongs to the hand programs: which one goes by the hand.
			main = switch (main) {
				case ARMOR_GLINT, LINE -> main;
				default -> phase == Phase.HAND ? ProgramId.HAND : ProgramId.HAND_WATER;
			};
		}
		return new Target(main, stageOf(main, phase));
	}

	/**
	 * @param assignedMain   the program another mod assigned to this pipeline, or null
	 * @param assignedShadow the shadow program another mod assigned to this pipeline, or null
	 * @return the program to use, or null when the pipeline should keep its own shaders
	 */
	public static Target classify(RenderPipeline pipeline, Phase phase, ProgramId assignedMain, ProgramId assignedShadow) {
		if (assignedMain != null || assignedShadow != null) {
			Target target = assigned(pipeline, phase, assignedMain, assignedShadow);
			if (target != null || phase == Phase.SHADOW || assignedMain != null) return target;
		}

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
		} else if (isScoria(vertex)) {
			if (phase == Phase.SHADOW) return location.contains("translucent") ? new Target(ProgramId.SHADOW_WATER, STAGE_TERRAIN_TRANSLUCENT) : new Target(ProgramId.SHADOW_CUTOUT, STAGE_TERRAIN_CUTOUT);
			return location.contains("translucent") ? new Target(ProgramId.WATER, STAGE_TERRAIN_TRANSLUCENT) : new Target(ProgramId.TERRAIN_SOLID, STAGE_TERRAIN_SOLID);
		} else if ((phase == Phase.HAND || phase == Phase.HAND_TRANSLUCENT) && !MOD_HAND_OWN && drawsLikeAHeldThing(pipeline)) {
			// What another mod lays on a thing in the hand with shaders of its own (an outline around an enchanted
			// sword): a pack's hand program may put the hand somewhere else than the game does, so it draws this too.
			shader = "core/item";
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

		if (phase == Phase.HAND || phase == Phase.HAND_TRANSLUCENT) {
			// A hand and what it holds are drawn as one thing: solid ahead of the deferred programs, or, when it
			// holds a see-through block, after everything else.
			ProgramId hand = phase == Phase.HAND ? ProgramId.HAND : ProgramId.HAND_WATER;
			int stage = phase == Phase.HAND ? STAGE_HAND_SOLID : STAGE_HAND_TRANSLUCENT;
			return switch (shader) {
				case "core/entity", "core/item", "core/block", "core/terrain", "core/particle", "core/rendertype_beacon_beam" -> new Target(hand, stage);
				case "core/glint" -> new Target(ProgramId.ARMOR_GLINT, stage);
				case "core/rendertype_lines" -> new Target(ProgramId.LINE, stage);
				case "core/text" -> isWorldText(pipeline) ? new Target(hand, stage) : null;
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
			case "core/text":
				// Signs, name tags and other text in the world; text without a lightmap is an overlay.
				return isWorldText(pipeline) ? new Target(ProgramId.ENTITIES_TRANSLUCENT, STAGE_ENTITIES) : null;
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
