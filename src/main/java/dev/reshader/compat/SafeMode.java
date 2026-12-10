package dev.reshader.compat;

import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Safe mode leaves the game untouched: none of ReShader's mixins are applied and no pack is loaded.
 * It is there to find out whether a problem has to do with ReShader at all. Switched on with
 * {@code safeMode=true} in {@code config/reshader.properties} or {@code -Dreshader.safeMode=true}.
 *
 * <p>Read while mixins are being set up, so this class may use nothing of the game.
 */
public final class SafeMode {
	public static final boolean ON = read();

	private SafeMode() {
	}

	private static boolean read() {
		if (Boolean.getBoolean("reshader.safeMode")) return true;
		try {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("reshader.properties");
			if (!Files.isRegularFile(file)) return false;
			Properties p = new Properties();
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				p.load(reader);
			}
			return "true".equalsIgnoreCase(p.getProperty("safeMode", "false").trim());
		} catch (Exception e) {
			return false;
		}
	}
}
