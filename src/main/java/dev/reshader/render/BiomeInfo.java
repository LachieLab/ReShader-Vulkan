package dev.reshader.render;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Numeric biome identifiers for the {@code biome}, {@code biome_category} and
 * {@code biome_precipitation} uniforms and the constants packs compare them with.
 */
public final class BiomeInfo {
	private static final List<String> CATEGORIES = List.of(
		"NONE", "TAIGA", "EXTREME_HILLS", "JUNGLE", "MESA", "PLAINS", "SAVANNA", "ICY", "THE_END", "BEACH", "FOREST",
		"OCEAN", "DESERT", "RIVER", "SWAMP", "MUSHROOM", "NETHER", "MOUNTAIN", "UNDERGROUND"
	);

	private static final Map<String, Integer> IDS = new HashMap<>();

	private BiomeInfo() {
	}

	/** A stable (per session) id for a biome path such as {@code plains}. */
	public static synchronized int id(String path) {
		Integer id = IDS.get(path);
		if (id == null) {
			id = IDS.size();
			IDS.put(path, id);
		}
		return id;
	}

	/** Value of a {@code BIOME_*}, {@code CAT_*} or {@code PPT_*} constant, or null. */
	public static Double constant(String name) {
		if (name.startsWith("BIOME_")) return (double) id(name.substring(6).toLowerCase(Locale.ROOT));
		if (name.startsWith("CAT_")) {
			int index = CATEGORIES.indexOf(name.substring(4));
			return index < 0 ? null : (double) index;
		}
		return switch (name) {
			case "PPT_NONE" -> 0.0;
			case "PPT_RAIN" -> 1.0;
			case "PPT_SNOW" -> 2.0;
			default -> null;
		};
	}

	public static int id(Holder<Biome> biome) {
		return biome.unwrapKey().map(key -> id(key.identifier().getPath())).orElse(-1);
	}

	public static int precipitation(Level level, Holder<Biome> biome, BlockPos pos) {
		return switch (biome.value().getPrecipitationAt(pos, level.getSeaLevel())) {
			case NONE -> 0;
			case RAIN -> 1;
			case SNOW -> 2;
		};
	}

	public static int category(Holder<Biome> biome) {
		String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		String category;
		if (biome.is(BiomeTags.IS_NETHER)) category = "NETHER";
		else if (biome.is(BiomeTags.IS_END)) category = "THE_END";
		else if (path.contains("cave") || path.equals("deep_dark")) category = "UNDERGROUND";
		else if (path.contains("mushroom")) category = "MUSHROOM";
		else if (biome.is(BiomeTags.IS_OCEAN)) category = "OCEAN";
		else if (biome.is(BiomeTags.IS_RIVER)) category = "RIVER";
		else if (biome.is(BiomeTags.IS_BEACH)) category = "BEACH";
		else if (biome.is(BiomeTags.IS_BADLANDS)) category = "MESA";
		else if (biome.is(BiomeTags.IS_JUNGLE)) category = "JUNGLE";
		else if (biome.is(BiomeTags.IS_SAVANNA)) category = "SAVANNA";
		else if (biome.is(BiomeTags.IS_TAIGA)) category = "TAIGA";
		else if (path.contains("swamp")) category = "SWAMP";
		else if (path.contains("desert")) category = "DESERT";
		else if (path.contains("ice") || path.contains("snowy") || path.contains("frozen")) category = "ICY";
		else if (biome.is(BiomeTags.IS_MOUNTAIN)) category = "MOUNTAIN";
		else if (biome.is(BiomeTags.IS_HILL)) category = "EXTREME_HILLS";
		else if (biome.is(BiomeTags.IS_FOREST)) category = "FOREST";
		else if (path.contains("plains") || path.contains("meadow")) category = "PLAINS";
		else category = "NONE";
		return CATEGORIES.indexOf(category);
	}
}
