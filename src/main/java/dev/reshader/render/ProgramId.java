package dev.reshader.render;

/**
 * The geometry programs of the OptiFine/Iris pack format and their fallback order: when a pack
 * does not provide a program, the next one in the chain is used.
 */
public enum ProgramId {
	BASIC("gbuffers_basic", null),
	LINE("gbuffers_line", BASIC),
	TEXTURED("gbuffers_textured", BASIC),
	TEXTURED_LIT("gbuffers_textured_lit", TEXTURED),
	SKY_BASIC("gbuffers_skybasic", BASIC),
	SKY_TEXTURED("gbuffers_skytextured", TEXTURED),
	CLOUDS("gbuffers_clouds", TEXTURED),
	TERRAIN("gbuffers_terrain", TEXTURED_LIT),
	TERRAIN_SOLID("gbuffers_terrain_solid", TERRAIN),
	TERRAIN_CUTOUT("gbuffers_terrain_cutout", TERRAIN),
	DAMAGED_BLOCK("gbuffers_damagedblock", TERRAIN),
	BLOCK("gbuffers_block", TERRAIN),
	BLOCK_TRANSLUCENT("gbuffers_block_translucent", BLOCK),
	BEACON_BEAM("gbuffers_beaconbeam", TEXTURED),
	ENTITIES("gbuffers_entities", TEXTURED_LIT),
	ENTITIES_TRANSLUCENT("gbuffers_entities_translucent", ENTITIES),
	ENTITIES_GLOWING("gbuffers_entities_glowing", ENTITIES),
	LIGHTNING("gbuffers_lightning", ENTITIES),
	PARTICLES("gbuffers_particles", TEXTURED_LIT),
	PARTICLES_TRANSLUCENT("gbuffers_particles_translucent", PARTICLES),
	ARMOR_GLINT("gbuffers_armor_glint", TEXTURED),
	SPIDER_EYES("gbuffers_spidereyes", TEXTURED),
	HAND("gbuffers_hand", TEXTURED_LIT),
	HAND_WATER("gbuffers_hand_water", HAND),
	WEATHER("gbuffers_weather", TEXTURED_LIT),
	WATER("gbuffers_water", TERRAIN),

	SHADOW("shadow", null),
	SHADOW_SOLID("shadow_solid", SHADOW),
	SHADOW_CUTOUT("shadow_cutout", SHADOW),
	SHADOW_WATER("shadow_water", SHADOW),
	SHADOW_ENTITIES("shadow_entities", SHADOW),
	SHADOW_BLOCK("shadow_block", SHADOW),
	SHADOW_LIGHTNING("shadow_lightning", SHADOW_ENTITIES);

	public static final ProgramId[] VALUES = values();

	public final String fileName;
	public final ProgramId fallback;

	ProgramId(String fileName, ProgramId fallback) {
		this.fileName = fileName;
		this.fallback = fallback;
	}

	/** Shadow programs draw into the shadow targets rather than the colortex targets. */
	public boolean isShadow() {
		return this.fileName.startsWith("shadow");
	}
}
