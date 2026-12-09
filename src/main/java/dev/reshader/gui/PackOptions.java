package dev.reshader.gui;

import dev.reshader.ReShader;
import dev.reshader.pack.OptionDef;
import dev.reshader.pack.PackSource;
import dev.reshader.pack.PropertiesFile;
import dev.reshader.pack.ShaderPack;

import java.io.IOException;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * The options of one shader pack as the settings screens see them: what can be set, how the pack
 * wants it laid out and named, and the values being edited.
 */
public final class PackOptions {
	/** Name shown for the profile entry when the values match none of the pack's profiles. */
	public static final String CUSTOM_PROFILE = "";

	private final String packName;
	private final Path optionsFile;
	private final Map<String, OptionDef> defs;
	private final Map<String, String> values = new LinkedHashMap<>();
	private final Map<String, String> saved;
	private final Map<String, String> layout;
	private final Map<String, String> lang = new LinkedHashMap<>();
	private final Set<String> sliders = new HashSet<>();
	private final Map<String, Map<String, String>> profiles = new LinkedHashMap<>();
	/** Options that stay off whatever is chosen, because the renderer lacks what they need. */
	private final Set<String> unavailable = new HashSet<>();

	private PackOptions(String packName, Path optionsFile, Map<String, OptionDef> defs, Map<String, String> saved, Map<String, String> layout) {
		this.packName = packName;
		this.optionsFile = optionsFile;
		this.defs = defs;
		this.saved = saved;
		this.layout = layout;
		for (Map.Entry<String, String> e : saved.entrySet()) {
			if (defs.containsKey(e.getKey())) this.values.put(e.getKey(), e.getValue());
		}
	}

	/** Reads a pack's options without making it the active pack. */
	public static PackOptions load(Path packPath, String languageCode) throws Exception {
		Path optionsFile = ReShader.optionsFileOf(packPath);
		Map<String, String> saved = dev.reshader.config.ReShaderConfig.loadPackOptions(optionsFile);

		try (ShaderPack pack = ShaderPack.open(PackSource.open(packPath), new LinkedHashMap<>(saved), ReShader.environmentDefines())) {
			Map<String, OptionDef> defs = new LinkedHashMap<>(pack.allOptions());
			PropertiesFile properties = pack.shaderProperties();

			Map<String, String> layout = new LinkedHashMap<>();
			for (Map.Entry<String, String> e : properties.all().entrySet()) {
				String key = e.getKey();
				if (key.equals("screen") || key.startsWith("screen.") || key.equals("sliders") || key.startsWith("profile.")) layout.put(key, e.getValue());
			}

			PackOptions options = new PackOptions(packPath.getFileName().toString(), optionsFile, defs, saved, layout);
			options.unavailable.addAll(pack.heldOff());
			for (String name : words(layout.getOrDefault("sliders", ""))) options.sliders.add(name);
			for (Map.Entry<String, String> e : layout.entrySet()) {
				if (e.getKey().startsWith("profile.")) options.profiles.put(e.getKey().substring(8), new LinkedHashMap<>());
			}
			for (String profile : options.profiles.keySet()) options.resolveProfile(profile, options.profiles.get(profile), 0);

			options.readLanguage(pack, "en_us");
			if (languageCode != null && !languageCode.equalsIgnoreCase("en_us")) options.readLanguage(pack, languageCode);
			return options;
		}
	}

	private void readLanguage(ShaderPack pack, String code) {
		for (String path : pack.listFiles("lang")) {
			String file = path.substring(path.lastIndexOf('/') + 1);
			if (!file.equalsIgnoreCase(code + ".lang")) continue;
			String text = pack.source().readText(path);
			if (text == null) continue;
			Properties p = new Properties();
			try {
				p.load(new StringReader(text));
			} catch (IOException | IllegalArgumentException e) {
				ReShader.LOGGER.warn("Could not read {} of {}", path, this.packName, e);
				continue;
			}
			for (String key : p.stringPropertyNames()) this.lang.put(key, p.getProperty(key));
		}
	}

	private void resolveProfile(String name, Map<String, String> out, int depth) {
		if (depth > 16) return;
		for (String token : words(this.layout.getOrDefault("profile." + name, ""))) {
			if (token.startsWith("profile.")) {
				this.resolveProfile(token.substring(8), out, depth + 1);
			} else if (token.startsWith("!program.") || token.startsWith("program.")) {
				// Profiles may switch whole programs; those follow from the options here.
			} else if (token.startsWith("!")) {
				out.put(token.substring(1), "false");
			} else {
				int split = Math.max(token.indexOf('='), token.indexOf(':'));
				if (split > 0) out.put(token.substring(0, split), token.substring(split + 1));
				else out.put(token, "true");
			}
		}
	}

	static List<String> words(String text) {
		List<String> out = new ArrayList<>();
		for (String word : text.trim().split("\\s+")) {
			if (!word.isEmpty()) out.add(word);
		}
		return out;
	}

	// ---------------------------------------------------------------------------------- layout

	public String packName() {
		return this.packName;
	}

	public boolean hasOptions() {
		return !this.defs.isEmpty();
	}

	public OptionDef def(String name) {
		return this.defs.get(name);
	}

	/** Whether an option stays off whatever is chosen for it. */
	public boolean isUnavailable(String name) {
		return this.unavailable.contains(name);
	}

	public boolean isSlider(String name) {
		return this.sliders.contains(name);
	}

	public boolean hasProfiles() {
		return !this.profiles.isEmpty();
	}

	/**
	 * The entries of a screen in display order: option names, {@code [SUBSCREEN]} links,
	 * {@code <profile>} and {@code <empty>}.
	 *
	 * @param screen the screen's name, or null for the first screen
	 */
	public List<String> entries(String screen) {
		String spec = this.layout.get(screen == null ? "screen" : "screen." + screen);
		List<String> out = new ArrayList<>();

		if (spec == null) {
			if (screen == null) out.addAll(this.defs.keySet());
			return out;
		}

		for (String word : words(spec)) {
			if (word.equals("*")) {
				// Everything the pack placed on no screen at all.
				Set<String> placed = new HashSet<>();
				for (Map.Entry<String, String> e : this.layout.entrySet()) {
					if (e.getKey().equals("screen") || (e.getKey().startsWith("screen.") && !e.getKey().endsWith(".columns"))) placed.addAll(words(e.getValue()));
				}
				for (String name : this.defs.keySet()) {
					if (!placed.contains(name)) out.add(name);
				}
			} else if (word.startsWith("[") || word.startsWith("<") || this.defs.containsKey(word)) {
				out.add(word);
			}
		}
		return out;
	}

	public int columns(String screen) {
		String value = this.layout.get(screen == null ? "screen.columns" : "screen." + screen + ".columns");
		if (value != null) {
			try {
				return Math.clamp(Integer.parseInt(value.trim()), 1, 4);
			} catch (NumberFormatException ignored) {
			}
		}
		return 2;
	}

	// ---------------------------------------------------------------------------------- naming

	private String text(String key) {
		return this.lang.get(key);
	}

	public String optionName(String name) {
		String text = this.text("option." + name);
		return text != null ? text : name;
	}

	/** The pack's explanation of an option, or an empty string. */
	public String optionComment(String name) {
		String text = this.text("option." + name + ".comment");
		if (text != null) return text;
		OptionDef def = this.defs.get(name);
		return def == null ? "" : def.comment;
	}

	public String screenName(String screen) {
		String text = this.text("screen." + screen);
		return text != null ? text : screen;
	}

	public String screenComment(String screen) {
		String text = this.text("screen." + screen + ".comment");
		return text != null ? text : "";
	}

	public String profileName(String profile) {
		String text = this.text("profile." + profile);
		return text != null ? text : profile;
	}

	public String profileComment(String profile) {
		String text = this.text("profile." + profile + ".comment");
		return text != null ? text : "";
	}

	/** How a value of a non-boolean option is shown. */
	public String valueName(String option, String value) {
		String text = this.text("value." + option + "." + value);
		if (text != null) return text;
		String prefix = this.text("prefix." + option);
		String suffix = this.text("suffix." + option);
		return (prefix == null ? "" : prefix) + value + (suffix == null ? "" : suffix);
	}

	// ---------------------------------------------------------------------------------- values

	public String value(String name) {
		String value = this.values.get(name);
		if (value != null) return value;
		OptionDef def = this.defs.get(name);
		return def == null ? "" : def.defaultValue;
	}

	public boolean isDefault(String name) {
		OptionDef def = this.defs.get(name);
		return def == null || def.defaultValue.equals(this.value(name));
	}

	public void set(String name, String value) {
		OptionDef def = this.defs.get(name);
		if (def == null) return;
		if (def.isBoolean()) value = value.toLowerCase(Locale.ROOT);
		if (def.defaultValue.equals(value)) this.values.remove(name);
		else this.values.put(name, value);
	}

	/** The values an option can take, the current one included. */
	public List<String> choices(String name) {
		OptionDef def = this.defs.get(name);
		if (def == null) return List.of();
		List<String> choices = new ArrayList<>(def.allowedValues);
		if (!choices.contains(def.defaultValue)) choices.add(def.defaultValue);
		String current = this.value(name);
		if (!choices.contains(current)) choices.add(current);
		return choices;
	}

	/** Moves an option to its next (or previous) value. */
	public void cycle(String name, boolean backwards) {
		List<String> choices = this.choices(name);
		if (choices.isEmpty()) return;
		int index = choices.indexOf(this.value(name));
		this.set(name, choices.get(Math.floorMod(index + (backwards ? -1 : 1), choices.size())));
	}

	public void resetAll() {
		this.values.clear();
	}

	public List<String> profileNames() {
		return new ArrayList<>(this.profiles.keySet());
	}

	/** The profile the current values amount to, or {@link #CUSTOM_PROFILE}. */
	public String currentProfile() {
		for (Map.Entry<String, Map<String, String>> profile : this.profiles.entrySet()) {
			boolean matches = true;
			for (Map.Entry<String, String> e : profile.getValue().entrySet()) {
				if (this.defs.containsKey(e.getKey()) && !this.value(e.getKey()).equalsIgnoreCase(e.getValue())) {
					matches = false;
					break;
				}
			}
			if (matches) return profile.getKey();
		}
		return CUSTOM_PROFILE;
	}

	public void applyProfile(String profile) {
		Map<String, String> settings = this.profiles.get(profile);
		if (settings == null) return;
		for (Map.Entry<String, String> e : settings.entrySet()) this.set(e.getKey(), e.getValue());
	}

	public void cycleProfile(boolean backwards) {
		List<String> names = this.profileNames();
		if (names.isEmpty()) return;
		int index = names.indexOf(this.currentProfile());
		int next = index < 0 ? (backwards ? names.size() - 1 : 0) : Math.floorMod(index + (backwards ? -1 : 1), names.size());
		this.applyProfile(names.get(next));
	}

	public boolean changed() {
		Map<String, String> before = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : this.saved.entrySet()) {
			if (this.defs.containsKey(e.getKey())) before.put(e.getKey(), e.getValue());
		}
		return !before.equals(this.values);
	}

	/** Writes the values to the pack's option file (the format Iris and OptiFine use). */
	public void save() {
		Properties p = new Properties();
		// Settings of options this version of the pack does not have are kept for the one that does.
		for (Map.Entry<String, String> e : this.saved.entrySet()) {
			if (!this.defs.containsKey(e.getKey())) p.setProperty(e.getKey(), e.getValue());
		}
		for (Map.Entry<String, String> e : this.values.entrySet()) p.setProperty(e.getKey(), e.getValue());

		try {
			if (p.isEmpty()) {
				Files.deleteIfExists(this.optionsFile);
				return;
			}
			try (Writer writer = Files.newBufferedWriter(this.optionsFile, StandardCharsets.UTF_8)) {
				p.store(writer, "Shader pack settings of " + this.packName);
			}
		} catch (IOException e) {
			ReShader.LOGGER.warn("Could not write {}", this.optionsFile, e);
		}
	}
}
