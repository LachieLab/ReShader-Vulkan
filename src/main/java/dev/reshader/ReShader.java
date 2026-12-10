package dev.reshader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import dev.reshader.compat.SafeMode;
import dev.reshader.config.ReShaderConfig;
import dev.reshader.dev.DevHarness;
import dev.reshader.diag.StallWatchdog;
import dev.reshader.gui.Controls;
import dev.reshader.gui.ShaderPackScreen;
import dev.reshader.pack.PackSource;
import dev.reshader.pack.ShaderPack;
import dev.reshader.pack.StandardDefines;
import dev.reshader.render.DeviceFeatures;
import dev.reshader.render.KnownVariants;
import dev.reshader.render.ShaderRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public final class ReShader implements ClientModInitializer {
	public static final String MOD_ID = "reshader";
	public static final Logger LOGGER = LoggerFactory.getLogger("ReShader");

	/** File name of the pack that ships inside the mod. */
	public static final String BUNDLED_PACK = "Pumice.zip";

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
		boolean firstRun = config.load();

		// A freeze is looked for whether or not anything else of ReShader runs.
		ClientTickEvents.END_CLIENT_TICK.register(client -> StallWatchdog.beat());
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			logGraphics();
			StallWatchdog.start(config.stallReportSeconds, FabricLoader.getInstance().getGameDir().resolve("logs"), ReShader::describe);
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> StallWatchdog.closing());
		LOGGER.info("{}", describe());
		if (SafeMode.ON) {
			LOGGER.warn("Safe mode is on: ReShader changes nothing in the game and loads no shader pack. Set safeMode=false in config/reshader.properties to use it again.");
			return;
		}

		try {
			Files.createDirectories(shaderPacksDirectory());
		} catch (Exception e) {
			LOGGER.warn("Could not create the shaderpacks folder", e);
		}

		// The pack that ships with the mod; a new installation with no other choice starts on it.
		if (installBundledPack() && firstRun && config.shaderPack.isEmpty()) {
			config.shaderPack = BUNDLED_PACK;
			config.save();
		}

		Controls.register();
		KnownVariants.load(FabricLoader.getInstance().getConfigDir().resolve("reshader-pipelines.txt"));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> KnownVariants.save());
		// What the pack has made on the graphics device is handed back before the device goes.
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ShaderRenderer.setPack(null));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> reloadPack());
		DevHarness.init();
	}

	/** One line saying which ReShader this is and what it is set to do. */
	public static String describe() {
		FabricLoader loader = FabricLoader.getInstance();
		String version = loader.getModContainer(MOD_ID).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
		String sodium = loader.getModContainer("sodium").map(mod -> "Sodium " + mod.getMetadata().getVersion().getFriendlyString()).orElse("no Sodium");
		String shaders = SafeMode.ON ? "safe mode (nothing applied)"
			: config == null ? "not set up"
			: !config.enabled ? "shaders off"
			: config.shaderPack.isEmpty() ? "shaders on, no pack chosen"
			: "shaders on, pack " + config.shaderPack;
		return "ReShader " + version + ": " + shaders + "; " + sodium + ", " + loader.getAllMods().size() + " mods";
	}

	private static void logGraphics() {
		try {
			DeviceInfo info = RenderSystem.getDevice().getDeviceInfo();
			LOGGER.info("Graphics: {} on {} ({}), driver {}", info.backendName(), info.name(), info.vendorName(), info.driverInfo());
			if (SafeMode.ON) return;
			if (!info.backendName().toLowerCase(Locale.ROOT).contains("vulkan")) {
				LOGGER.warn("The game is not running on Vulkan. ReShader is made for the Vulkan backend: Options > Video Settings > Graphics API.");
			} else if (!DeviceFeatures.independentBlend()) {
				LOGGER.warn("This graphics device does not blend each colour buffer in its own way, which shader packs rely on; they may draw wrongly or not at all.");
			}
		} catch (RuntimeException e) {
			LOGGER.warn("Could not read the graphics device", e);
		}
	}

	/** Writes the bundled pack into the shaderpacks folder unless that exact file is there already. */
	private static boolean installBundledPack() {
		try (InputStream in = ReShader.class.getResourceAsStream("/reshader/packs/" + BUNDLED_PACK)) {
			if (in == null) return false;
			byte[] data = in.readAllBytes();
			Path target = shaderPacksDirectory().resolve(BUNDLED_PACK);
			if (Files.isRegularFile(target) && Files.size(target) == data.length && Arrays.equals(Files.readAllBytes(target), data)) return true;
			Files.write(target, data);
			LOGGER.info("Installed the bundled shader pack {}", BUNDLED_PACK);
			return true;
		} catch (IOException e) {
			LOGGER.warn("Could not install the bundled shader pack", e);
			return false;
		}
	}

	/** The names of the packs in the shaderpacks folder, sorted. */
	public static List<String> installedPacks() {
		Path packs = shaderPacksDirectory();
		if (!Files.isDirectory(packs)) return List.of();
		try (Stream<Path> list = Files.list(packs)) {
			return list.filter(ReShaderConfig::looksLikePack).map(path -> path.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).toList();
		} catch (IOException e) {
			LOGGER.warn("Could not list {}", packs, e);
			return List.of();
		}
	}

	/** Chooses a pack and whether shaders are on, remembers both and applies them. */
	public static void selectPack(String pack, boolean enabled) {
		if (config == null) return;
		config.shaderPack = pack == null ? "" : pack;
		config.enabled = enabled;
		config.save();
		reloadPack();
	}

	/** The file holding the user's settings for a pack: its name plus ".txt", next to it. */
	public static Path optionsFileOf(Path pack) {
		return pack.resolveSibling(pack.getFileName().toString() + ".txt");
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
		return new ShaderPackScreen(parent instanceof Screen screen ? screen : null);
	}

	/** (Re)loads the configured pack. Safe to call from any thread. */
	public static void reloadPack() {
		if (SafeMode.ON) return;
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
				} catch (Exception | LinkageError e) {
					LOGGER.error("Could not open shader pack {}; shaders are off", path, e);
				}
			} else {
				LOGGER.info("Shaders are off");
			}
			ShaderRenderer.setPack(pack);
		});
	}

	private static ShaderPack openPack(Path path) throws Exception {
		PackSource source = PackSource.open(path);
		Map<String, String> options = ReShaderConfig.loadPackOptions(optionsFileOf(path));
		ShaderPack pack = ShaderPack.open(source, options, environmentDefines());
		for (String option : pack.heldOff()) {
			LOGGER.info("{}: the option {} needs compute shaders, which the renderer does not have; it is off", pack.name(), option);
		}
		return pack;
	}

	/** The macros describing the game, system and graphics card that packs may test. */
	public static Map<String, String> environmentDefines() {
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
