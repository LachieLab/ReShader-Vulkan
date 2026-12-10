package dev.reshader.config;

import dev.reshader.ReShader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/** User settings, stored in {@code config/reshader.properties}. */
public final class ReShaderConfig {
	private final Path file;
	public boolean enabled = true;
	/** File or folder name inside the shaderpacks directory; empty for none. */
	public String shaderPack = "";
	/**
	 * File name under which ReShader last put its own pack into the shaderpacks directory; empty when it
	 * has kept no record yet. Kept by ReShader, see {@link dev.reshader.pack.BundledPack}.
	 */
	public String bundledPack = "";
	/** Seconds the render thread may stand still before its whereabouts are written down; 0 for never. */
	public int stallReportSeconds = 20;
	/** Leaves the game untouched at the next start, see {@link dev.reshader.compat.SafeMode}. */
	public boolean safeMode;
	/** Gives the wait before the window's swapchain is replaced a time limit, see {@link dev.reshader.diag.SurfaceWatch}. */
	public boolean boundedSurfaceWait = true;
	/**
	 * Whether the graphics driver may take the screen over for itself while the game fills it (what Windows
	 * drivers call exclusive fullscreen). False asks it not to, see {@link dev.reshader.render.DeviceFeatures}.
	 */
	public boolean driverExclusiveFullscreen = true;

	public ReShaderConfig(Path file) {
		this.file = file;
	}

	/**
	 * Reads the settings.
	 *
	 * @return true when there were none yet and they were made up from what is installed
	 */
	public boolean load() {
		if (!Files.isRegularFile(this.file)) {
			this.firstRun();
			return true;
		}
		Properties p = new Properties();
		try (Reader reader = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
			p.load(reader);
		} catch (IOException e) {
			ReShader.LOGGER.warn("Could not read {}", this.file, e);
			return false;
		}
		this.enabled = !"false".equalsIgnoreCase(p.getProperty("enabled", "true").trim());
		this.shaderPack = p.getProperty("shaderPack", "").trim();
		this.bundledPack = p.getProperty("bundledPack", "").trim();
		this.safeMode = "true".equalsIgnoreCase(p.getProperty("safeMode", "false").trim());
		this.boundedSurfaceWait = !"false".equalsIgnoreCase(p.getProperty("boundedSurfaceWait", "true").trim());
		this.driverExclusiveFullscreen = !"false".equalsIgnoreCase(p.getProperty("driverExclusiveFullscreen", "true").trim());
		try {
			this.stallReportSeconds = Math.max(0, Integer.parseInt(p.getProperty("stallReportSeconds", "20").trim()));
		} catch (NumberFormatException e) {
			this.stallReportSeconds = 20;
		}
		// Settings that came with a newer version are written out, so that they can be found.
		if (p.getProperty("safeMode") == null || p.getProperty("stallReportSeconds") == null || p.getProperty("boundedSurfaceWait") == null
			|| p.getProperty("driverExclusiveFullscreen") == null) this.save();
		return false;
	}

	/**
	 * Without settings of its own, ReShader starts from what is already there: the pack chosen in
	 * Iris if its settings file exists, otherwise the only pack in the shaderpacks folder.
	 */
	private void firstRun() {
		Path iris = this.file.resolveSibling("iris.properties");
		if (Files.isRegularFile(iris)) {
			Properties p = new Properties();
			try (Reader reader = Files.newBufferedReader(iris, StandardCharsets.UTF_8)) {
				p.load(reader);
				this.shaderPack = p.getProperty("shaderPack", "").trim();
				this.enabled = !"false".equalsIgnoreCase(p.getProperty("enableShaders", "true").trim());
				if (!this.shaderPack.isEmpty()) ReShader.LOGGER.info("Taking over the shader pack selected in Iris: {}", this.shaderPack);
			} catch (IOException | IllegalArgumentException e) {
				ReShader.LOGGER.warn("Could not read {}", iris, e);
			}
		}

		Path packs = ReShader.shaderPacksDirectory();
		if (!this.shaderPack.isEmpty() && !Files.exists(packs.resolve(this.shaderPack))) this.shaderPack = "";
		if (this.shaderPack.isEmpty() && Files.isDirectory(packs)) {
			try (Stream<Path> list = Files.list(packs)) {
				List<String> found = list.filter(ReShaderConfig::looksLikePack).map(path -> path.getFileName().toString()).sorted().toList();
				if (found.size() == 1) {
					this.shaderPack = found.get(0);
					ReShader.LOGGER.info("Selecting the only installed shader pack: {}", this.shaderPack);
				}
			} catch (IOException e) {
				ReShader.LOGGER.warn("Could not list {}", packs, e);
			}
		}
		this.save();
	}

	/** A zip file, or a folder with a "shaders" folder in it. */
	public static boolean looksLikePack(Path path) {
		String name = path.getFileName().toString();
		if (name.startsWith(".")) return false;
		if (Files.isDirectory(path)) return Files.isDirectory(path.resolve("shaders"));
		return name.toLowerCase(Locale.ROOT).endsWith(".zip") && Files.isRegularFile(path);
	}

	public void save() {
		Properties p = new Properties();
		p.setProperty("enabled", Boolean.toString(this.enabled));
		p.setProperty("shaderPack", this.shaderPack);
		p.setProperty("bundledPack", this.bundledPack);
		p.setProperty("stallReportSeconds", Integer.toString(this.stallReportSeconds));
		p.setProperty("safeMode", Boolean.toString(this.safeMode));
		p.setProperty("boundedSurfaceWait", Boolean.toString(this.boundedSurfaceWait));
		p.setProperty("driverExclusiveFullscreen", Boolean.toString(this.driverExclusiveFullscreen));
		try {
			Files.createDirectories(this.file.getParent());
			try (Writer writer = Files.newBufferedWriter(this.file, StandardCharsets.UTF_8)) {
				p.store(writer, "ReShader settings. safeMode=true leaves the game untouched at the next start; stallReportSeconds=0 turns freeze reports off; boundedSurfaceWait=false makes the game wait for the graphics driver without a time limit again when the window surface is rebuilt; driverExclusiveFullscreen=false asks the graphics driver not to take the screen over for itself in fullscreen (experimental, for fullscreen that freezes or flickers); bundledPack is the file ReShader last installed its own shader pack as, and is kept by ReShader");
			}
		} catch (IOException e) {
			ReShader.LOGGER.warn("Could not write {}", this.file, e);
		}
	}

	/** Reads a pack's option file ({@code shaderpacks/<pack>.txt}, the same format Iris and OptiFine use). */
	public static Map<String, String> loadPackOptions(Path file) {
		Map<String, String> options = new LinkedHashMap<>();
		if (!Files.isRegularFile(file)) return options;
		Properties p = new Properties();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			p.load(reader);
		} catch (IOException e) {
			ReShader.LOGGER.warn("Could not read {}", file, e);
			return options;
		}
		for (String key : p.stringPropertyNames()) options.put(key, p.getProperty(key).trim());
		return options;
	}
}
