package dev.reshader.compat;

import dev.reshader.ReShader;
import dev.reshader.render.ShadowTerrain;
import net.fabricmc.loader.api.FabricLoader;

/** Entry points to the integrations with other mods; nothing here loads a class of another mod unless that mod is present. */
public final class Compat {
	public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

	private static ShadowTerrain shadowTerrain;
	private static boolean shadowTerrainFailed;

	private Compat() {
	}

	/** Keeps the Sodium classes out of this class's own constant pool resolution. */
	private static final class Sodium {
		static ShadowTerrain shadowTerrain() {
			return new dev.reshader.compat.sodium.SodiumShadowTerrain();
		}
	}

	/** The renderer that draws terrain into the shadow map when the game's own is not in use, or null. */
	public static ShadowTerrain shadowTerrain() {
		if (!SODIUM || shadowTerrainFailed) return null;
		if (shadowTerrain == null) {
			try {
				shadowTerrain = Sodium.shadowTerrain();
			} catch (Throwable t) {
				disableShadowTerrain(t);
			}
		}
		return shadowTerrain;
	}

	/** Whether another mod has replaced the game's terrain renderer. */
	public static boolean replacesTerrain() {
		return SODIUM;
	}

	public static void disableShadowTerrain(Throwable cause) {
		if (!shadowTerrainFailed) {
			ReShader.LOGGER.error("This version of Sodium is not supported by the shadow pass; terrain will not cast shadows", cause);
		}
		shadowTerrainFailed = true;
		shadowTerrain = null;
	}
}
