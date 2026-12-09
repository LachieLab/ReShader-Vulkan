package dev.reshader.config;

import dev.reshader.ReShader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/** User settings, stored in {@code config/reshader.properties}. */
public final class ReShaderConfig {
	private final Path file;
	public boolean enabled = true;
	/** File or folder name inside the shaderpacks directory; empty for none. */
	public String shaderPack = "";

	public ReShaderConfig(Path file) {
		this.file = file;
	}

	public void load() {
		if (!Files.isRegularFile(this.file)) return;
		Properties p = new Properties();
		try (Reader reader = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
			p.load(reader);
		} catch (IOException e) {
			ReShader.LOGGER.warn("Could not read {}", this.file, e);
			return;
		}
		this.enabled = !"false".equalsIgnoreCase(p.getProperty("enabled", "true").trim());
		this.shaderPack = p.getProperty("shaderPack", "").trim();
	}

	public void save() {
		Properties p = new Properties();
		p.setProperty("enabled", Boolean.toString(this.enabled));
		p.setProperty("shaderPack", this.shaderPack);
		try {
			Files.createDirectories(this.file.getParent());
			try (Writer writer = Files.newBufferedWriter(this.file, StandardCharsets.UTF_8)) {
				p.store(writer, "ReShader settings");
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
