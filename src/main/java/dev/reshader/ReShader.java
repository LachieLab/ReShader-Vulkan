package dev.reshader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import dev.reshader.config.ReShaderConfig;
import dev.reshader.dev.DevHarness;
import dev.reshader.pack.PackSource;
import dev.reshader.pack.ShaderPack;
import dev.reshader.pack.StandardDefines;
import dev.reshader.render.ShaderRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

public final class ReShader implements ClientModInitializer {
	public static final String MOD_ID = "reshader";
	public static final Logger LOGGER = LoggerFactory.getLogger("ReShader");

	private static ReShaderConfig config;

	public static ReShaderConfig config() {
		return config;
	}

	public static Path shaderPacksDirectory() {
		return FabricLoader.getInstance().getGameDir().resolve("shaderpacks");
	}

	@Override
	public void onInitializeClient() {
		config = new ReShaderConfig(FabricLoader.getInstance().getConfigDir().resolve("reshader.properties"));
		config.load();

		try {
			Files.createDirectories(shaderPacksDirectory());
		} catch (Exception e) {
			LOGGER.warn("Could not create the shaderpacks folder", e);
		}

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> reloadPack());
		DevHarness.init();
	}

	/** Turns shader packs on or off, remembers the choice and applies it. */
	public static void setShadersEnabled(boolean enabled) {
		if (config == null || config.enabled == enabled) return;
		config.enabled = enabled;
		config.save();
		reloadPack();
	}

	/**
	 * The screen for choosing and configuring shader packs.
	 *
	 * @param parent the screen to return to (a {@code Screen}); may be null
	 */
	public static Object createPackScreen(Object parent) {
		// The selection screen is not written yet; stay on the caller's screen until it is.
		return parent;
	}

	/** (Re)loads the configured pack. Safe to call from any thread. */
	public static void reloadPack() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			ShaderPack pack = null;
			// Development switch: -Dreshader.dev=<path to a pack folder or zip> overrides the configured pack.
			String dev = System.getProperty("reshader.dev", "");
			Path path = !dev.isEmpty() ? Path.of(dev) : config.enabled && !config.shaderPack.isEmpty() ? shaderPacksDirectory().resolve(config.shaderPack) : null;

			if (path != null) {
				try {
					pack = openPack(path);
					LOGGER.info("Using shader pack {}", pack.name());
				} catch (Exception e) {
					LOGGER.error("Could not open shader pack {}", path, e);
				}
			}
			ShaderRenderer.setPack(pack);
		});
	}

	private static ShaderPack openPack(Path path) throws Exception {
		PackSource source = PackSource.open(path);
		Path optionsFile = path.resolveSibling(path.getFileName().toString() + ".txt");
		Map<String, String> options = ReShaderConfig.loadPackOptions(optionsFile);
		return new ShaderPack(source, options, environmentDefines());
	}

	private static Map<String, String> environmentDefines() {
		String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String os = osName.contains("win") ? "MC_OS_WINDOWS" : osName.contains("mac") ? "MC_OS_MAC" : osName.contains("linux") ? "MC_OS_LINUX" : "MC_OS_UNKNOWN";

		DeviceInfo info = RenderSystem.getDevice().getDeviceInfo();
		String vendorName = (info.vendorName() + " " + info.name()).toLowerCase(Locale.ROOT);
		String vendor;
		String renderer;
		if (vendorName.contains("nvidia") || vendorName.contains("geforce")) {
			vendor = "MC_GL_VENDOR_NVIDIA";
			renderer = vendorName.contains("quadro") ? "MC_GL_RENDERER_QUADRO" : "MC_GL_RENDERER_GEFORCE";
		} else if (vendorName.contains("amd") || vendorName.contains("radeon") || vendorName.contains("ati ")) {
			vendor = "MC_GL_VENDOR_AMD";
			renderer = "MC_GL_RENDERER_RADEON";
		} else if (vendorName.contains("intel")) {
			vendor = "MC_GL_VENDOR_INTEL";
			renderer = "MC_GL_RENDERER_INTEL";
		} else if (vendorName.contains("apple")) {
			vendor = "MC_GL_VENDOR_APPLE";
			renderer = "MC_GL_RENDERER_APPLE";
		} else if (vendorName.contains("mesa") || vendorName.contains("llvmpipe")) {
			vendor = "MC_GL_VENDOR_MESA";
			renderer = "MC_GL_RENDERER_MESA";
		} else {
			vendor = "MC_GL_VENDOR_OTHER";
			renderer = "MC_GL_RENDERER_OTHER";
		}

		int mipLevels = Minecraft.getInstance().options.mipmapLevels().get();
		String version = SharedConstants.getCurrentVersion().name();
		return StandardDefines.create(StandardDefines.formatVersion(version), os, vendor, renderer, mipLevels);
	}
}
