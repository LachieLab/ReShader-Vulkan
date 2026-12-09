package dev.reshader.pack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A loaded shader pack: file access, option values and program sources.
 */
public final class ShaderPack implements AutoCloseable {
	private final PackSource source;
	private final Map<String, String> optionOverrides;
	private final OptionScanner options;
	private final Map<String, String> defines;
	private final Map<String, String> fileCache = new HashMap<>();
	private final Map<String, ProgramSource> programCache = new HashMap<>();
	private PropertiesFile shaderProperties;
	private PackDirectives directives;
	private final Set<String> missingFeatures;
	private boolean scannedAll;
	private Map<String, String> dimensionFolders;
	private Set<String> heldOff = Set.of();

	/**
	 * Opens a pack, holding off the options that cannot work here. A pack names the option that
	 * switches a compute program on ({@code program.<name>.enabled = OPTION}); the renderer runs no
	 * compute programs, and with the option off the pack takes the path it has for when that
	 * program does not run - instead of reading results nothing has produced.
	 *
	 * @param optionOverrides user-chosen option values (name to value)
	 * @param defines         environment macros (MC_VERSION, IS_IRIS, ...)
	 */
	public static ShaderPack open(PackSource source, Map<String, String> optionOverrides, Map<String, String> defines) {
		Map<String, String> given = new LinkedHashMap<>(defines);
		ShaderPack pack = new ShaderPack(source, optionOverrides, defines);
		Set<String> held = pack.optionsNeedingCompute();
		if (held.isEmpty()) return pack;

		Map<String, String> values = new LinkedHashMap<>(optionOverrides);
		for (String name : held) values.put(name, "false");
		ShaderPack result = new ShaderPack(source, values, given);
		result.heldOff = held;
		return result;
	}

	/**
	 * @param optionOverrides user-chosen option values (name to value)
	 * @param defines         environment macros (MC_VERSION, IS_IRIS, ...)
	 */
	public ShaderPack(PackSource source, Map<String, String> optionOverrides, Map<String, String> defines) {
		this.source = source;
		this.optionOverrides = optionOverrides;
		this.options = new OptionScanner(optionOverrides);
		this.defines = defines;

		// Packs list the optional format features they can use; each available one becomes a macro
		// that both the properties file and the programs may test.
		PropertiesFile properties = PropertiesFile.parse(source.readText("shaders.properties"), this.propertyMacros());
		for (String feature : PackDirectives.enabledFeatures(properties)) defines.put("IRIS_FEATURE_" + feature, "");
		this.missingFeatures = PackDirectives.missingFeatures(properties);
	}

	/** Options that are switched off whatever the user chose, because they need compute programs. */
	public Set<String> heldOff() {
		return this.heldOff;
	}

	private static final java.util.regex.Pattern OPTION_NAME = java.util.regex.Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

	/** The switched-on options whose programs are compute programs only. */
	private Set<String> optionsNeedingCompute() {
		Set<String> compute = new HashSet<>(), other = new HashSet<>();
		for (String path : this.source.listAll("")) {
			String lower = PackSource.normalize(path).toLowerCase(java.util.Locale.ROOT);
			if (lower.endsWith(".csh")) compute.add(lower.substring(0, lower.length() - 4));
			else if (lower.endsWith(".fsh") || lower.endsWith(".vsh")) other.add(lower.substring(0, lower.length() - 4));
		}
		if (compute.isEmpty()) return Set.of();

		Set<String> held = new HashSet<>();
		Map<String, OptionDef> known = this.allOptions();
		for (Map.Entry<String, String> e : this.shaderProperties().withPrefix("program.").entrySet()) {
			String key = e.getKey();
			String option = e.getValue().trim();
			if (!key.endsWith(".enabled") || !OPTION_NAME.matcher(option).matches()) continue;
			OptionDef def = known.get(option);
			if (def == null || !def.isBoolean() || !"true".equalsIgnoreCase(this.options.valueOf(option))) continue;

			// The program is named with its folder or without; without, it is the one of that name in any folder.
			String program = key.substring(0, key.length() - ".enabled".length()).toLowerCase(java.util.Locale.ROOT);
			boolean isCompute = false, isOther = false;
			for (String path : compute) isCompute |= path.equals(program) || (!program.contains("/") && path.endsWith("/" + program));
			for (String path : other) isOther |= path.equals(program) || (!program.contains("/") && path.endsWith("/" + program));
			if (isCompute && !isOther) held.add(option);
		}
		return held;
	}

	/** Features the pack requires that ReShader does not provide. */
	public Set<String> missingFeatures() {
		return this.missingFeatures;
	}

	public PackDirectives directives() {
		if (this.directives == null) this.directives = new PackDirectives(this.shaderProperties(), this.propertyMacros());
		return this.directives;
	}

	public PackSource source() {
		return this.source;
	}

	public String name() {
		return this.source.name();
	}

	/** Reads a file with options applied (no include expansion). */
	private String readProcessed(String path) {
		String key = PackSource.normalize(path);
		if (this.fileCache.containsKey(key)) return this.fileCache.get(key);
		String text = this.source.readText(key);
		if (text != null) text = this.options.process(text);
		this.fileCache.put(key, text);
		return text;
	}

	private String resolveIncludes(String path) {
		if (this.readProcessed(path) == null) return null;
		StringBuilder sb = new StringBuilder(16384);
		this.expand(PackSource.normalize(path), sb, 0);
		return sb.toString();
	}

	private void expand(String path, StringBuilder out, int depth) {
		String text = this.readProcessed(path);
		if (text == null) {
			out.append("#error ReShader: included file not found: ").append(path).append('\n');
			return;
		}

		if (depth > 32) {
			out.append("#error ReShader: include depth exceeded at ").append(path).append('\n');
			return;
		}

		String dir = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
		int start = 0;
		int n = text.length();

		while (start <= n) {
			int end = text.indexOf('\n', start);
			if (end < 0) end = n;

			String target = includeTarget(text, start, end);
			if (target != null) {
				String resolved = target.startsWith("/") ? PackSource.normalize(target) : PackSource.normalize(dir + "/" + target);
				this.expand(resolved, out, depth + 1);
				out.append('\n');
			} else {
				out.append(text, start, end).append('\n');
			}

			if (end >= n) break;
			start = end + 1;
		}
	}

	/** Returns the path of an {@code #include} directive on the given line, or null. */
	private static String includeTarget(String text, int start, int end) {
		int i = start;
		while (i < end && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
		if (i >= end || text.charAt(i) != '#') return null;
		i++;
		while (i < end && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
		if (!text.startsWith("include", i)) return null;
		i += 7;
		while (i < end && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
		if (i >= end) return null;
		char open = text.charAt(i);
		if (open != '"' && open != '<') return null;
		char close = open == '"' ? '"' : '>';
		int e = text.indexOf(close, i + 1);
		if (e < 0 || e > end) return null;
		return text.substring(i + 1, e).trim();
	}

	/**
	 * Finds a program in a dimension's folder. A dimension with a folder of its own takes all of
	 * its programs from there; what the folder lacks is not drawn with the root's programs.
	 *
	 * @param dimensionFolder as returned by {@link #dimensionFolder}; null or empty for the root
	 * @return the program, or null when the pack does not provide it
	 */
	public ProgramSource program(String dimensionFolder, String name) {
		String key = (dimensionFolder == null ? "" : dimensionFolder) + "/" + name;
		if (this.programCache.containsKey(key)) return this.programCache.get(key);
		if (!this.directives().programEnabled(dimensionFolder, name)) {
			this.programCache.put(key, null);
			return null;
		}

		ProgramSource result = null;
		String folder = dimensionFolder == null || dimensionFolder.isEmpty() ? "" : dimensionFolder + "/";
		String fsh = folder + name + ".fsh";
		String vsh = folder + name + ".vsh";
		if (this.source.exists(fsh)) {
			String fragment = this.resolveIncludes(fsh);
			String vertex = this.source.exists(vsh) ? this.resolveIncludes(vsh) : null;
			result = new ProgramSource(name, vertex, fragment, this.defines);
		}

		this.programCache.put(key, result);
		return result;
	}

	/**
	 * The folder holding the programs for a dimension, or an empty string for the pack's root.
	 *
	 * <p>Packs name the folders in {@code dimension.properties} ({@code dimension.<folder> = <ids>},
	 * with {@code *} for every other dimension). Without that file, {@code world0}, {@code world-1}
	 * and {@code world1} stand for the Overworld, the Nether and the End, and {@code world0} also
	 * for any dimension a mod adds.
	 *
	 * @param dimension a dimension id such as {@code minecraft:the_nether}
	 */
	public String dimensionFolder(String dimension) {
		if (this.dimensionFolders == null) {
			Map<String, String> folders = new HashMap<>();
			PropertiesFile properties = this.properties("dimension.properties");
			for (Map.Entry<String, String> e : properties.withPrefix("dimension.").entrySet()) {
				for (String id : e.getValue().trim().split("\\s+")) {
					if (id.isEmpty()) continue;
					folders.put(id.equals("*") || id.contains(":") ? id : "minecraft:" + id, e.getKey());
				}
			}
			if (folders.isEmpty()) {
				if (this.hasPrograms("world0")) {
					folders.put("minecraft:overworld", "world0");
					folders.put("*", "world0");
				}
				if (this.hasPrograms("world-1")) folders.put("minecraft:the_nether", "world-1");
				if (this.hasPrograms("world1")) folders.put("minecraft:the_end", "world1");
			}
			this.dimensionFolders = folders;
		}

		String folder = this.dimensionFolders.get(dimension);
		if (folder == null) folder = this.dimensionFolders.get("*");
		return folder != null && this.hasPrograms(folder) ? folder : "";
	}

	private boolean hasPrograms(String folder) {
		if (!this.source.directoryExists(folder)) return false;
		for (String path : this.source.listAll(folder)) {
			String lower = path.toLowerCase();
			if (lower.endsWith(".fsh") || lower.endsWith(".vsh") || lower.endsWith(".csh")) return true;
		}
		return false;
	}

	/** Scans every shader file so that all options are known (needed for menus and properties). */
	public Map<String, OptionDef> allOptions() {
		if (!this.scannedAll) {
			this.scannedAll = true;
			Set<String> seen = new HashSet<>();
			for (String path : this.source.listAll("")) {
				String lower = path.toLowerCase();
				if (lower.endsWith(".vsh") || lower.endsWith(".fsh") || lower.endsWith(".gsh") || lower.endsWith(".csh")
					|| lower.endsWith(".glsl") || lower.endsWith(".inc") || lower.endsWith(".h")) {
					this.scan(PackSource.normalize(path), seen, 0);
				}
			}
		}
		return this.options.definitions();
	}

	/** Reads a shader file and whatever it includes; packs keep options in files of any name. */
	private void scan(String path, Set<String> seen, int depth) {
		if (!seen.add(path) || depth > 32) return;
		String text = this.readProcessed(path);
		if (text == null || text.indexOf("include") < 0) return;

		String dir = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
		int start = 0;
		int n = text.length();

		while (start < n) {
			int end = text.indexOf('\n', start);
			if (end < 0) end = n;
			String target = includeTarget(text, start, end);
			if (target != null) this.scan(target.startsWith("/") ? PackSource.normalize(target) : PackSource.normalize(dir + "/" + target), seen, depth + 1);
			start = end + 1;
		}
	}

	public String optionValue(String name) {
		return this.options.valueOf(name);
	}

	/** Macros visible to property files: environment defines plus the current option values. */
	public Map<String, String> propertyMacros() {
		Map<String, String> macros = new LinkedHashMap<>(this.defines);
		for (OptionDef def : this.allOptions().values()) {
			String value = this.options.valueOf(def.name);
			if (def.isBoolean()) {
				if ("true".equalsIgnoreCase(value)) macros.put(def.name, "");
			} else {
				macros.put(def.name, value);
			}
		}
		return macros;
	}

	public PropertiesFile shaderProperties() {
		if (this.shaderProperties == null) {
			this.shaderProperties = PropertiesFile.parse(this.source.readText("shaders.properties"), this.propertyMacros());
		}
		return this.shaderProperties;
	}

	public PropertiesFile properties(String path) {
		return PropertiesFile.parse(this.source.readText(path), this.propertyMacros());
	}

	public Map<String, String> optionOverrides() {
		return this.optionOverrides;
	}

	public List<String> listFiles(String directory) {
		return this.source.listAll(directory);
	}

	@Override
	public void close() {
		this.source.close();
	}
}
