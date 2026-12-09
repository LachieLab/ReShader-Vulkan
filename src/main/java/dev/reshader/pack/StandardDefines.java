package dev.reshader.pack;

import java.util.LinkedHashMap;
import java.util.Map;

/** The environment macros shader packs expect the loader to predefine. */
public final class StandardDefines {
	public static final String[] RENDER_STAGES = {
		"NONE", "SKY", "SUNSET", "CUSTOM_SKY", "SUN", "MOON", "STARS", "VOID", "TERRAIN_SOLID", "TERRAIN_CUTOUT_MIPPED",
		"TERRAIN_CUTOUT", "ENTITIES", "BLOCK_ENTITIES", "DESTROY", "OUTLINE", "DEBUG", "HAND_SOLID", "TERRAIN_TRANSLUCENT",
		"TRIPWIRE", "PARTICLES", "CLOUDS", "RAIN_SNOW", "WORLD_BORDER", "HAND_TRANSLUCENT"
	};

	private StandardDefines() {
	}

	/**
	 * @param mcVersion  Minecraft version formatted like Iris does (26.3 becomes "260300")
	 * @param os         one of MC_OS_WINDOWS, MC_OS_MAC, MC_OS_LINUX, MC_OS_UNKNOWN
	 * @param vendor     an MC_GL_VENDOR_* macro name
	 * @param renderer   an MC_GL_RENDERER_* macro name
	 * @param mipLevels  the game's mipmap level setting
	 */
	public static Map<String, String> create(String mcVersion, String os, String vendor, String renderer, int mipLevels) {
		Map<String, String> d = new LinkedHashMap<>();
		d.put("MC_VERSION", mcVersion);
		d.put("MC_MIPMAP_LEVEL", Integer.toString(mipLevels));
		// Packs gate Iris-specific code paths on these; ReShader follows Iris semantics.
		d.put("IS_IRIS", "");
		d.put("IRIS_VERSION", "11107");
		d.put("IS_RESHADER", "");
		d.put("MC_GL_VERSION", "460");
		d.put("MC_GLSL_VERSION", "460");
		d.put(os, "");
		d.put(vendor, "");
		d.put(renderer, "");
		d.put("MAX_COLOR_BUFFERS", "16");
		d.put("IRIS_TAG_SUPPORT", "2");
		// Packs take these for granted; surfaces without such maps get flat normals and no gloss.
		d.put("MC_NORMAL_MAP", "");
		d.put("MC_SPECULAR_MAP", "");
		d.put("MC_RENDER_QUALITY", "1.0");
		d.put("MC_SHADOW_QUALITY", "1.0");
		d.put("MC_HAND_DEPTH", "0.125");
		for (int i = 0; i < RENDER_STAGES.length; i++) d.put("MC_RENDER_STAGE_" + RENDER_STAGES[i], Integer.toString(i));
		return d;
	}

	public static String formatVersion(String version) {
		String[] parts = version.split("\\.");
		if (parts.length < 2) return version + "0000";
		String minor = parts[1].length() == 1 ? "0" + parts[1] : parts[1];
		String bugfix = parts.length < 3 ? "00" : (parts[2].length() == 1 ? "0" + parts[2] : parts[2]);
		return parts[0] + minor + bugfix;
	}
}
