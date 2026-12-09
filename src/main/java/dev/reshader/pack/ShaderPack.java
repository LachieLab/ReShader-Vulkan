package dev.reshader.pack;

import java.util.HashMap;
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
	 * Finds a program, looking in the dimension folder first and the pack root second.
	 *
	 * @param dimensionFolder e.g. "world-1", or null/empty for the root only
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
		String[] folders = dimensionFolder == null || dimensionFolder.isEmpty() ? new String[]{""} : new String[]{dimensionFolder + "/", ""};

		for (String folder : folders) {
			String fsh = folder + name + ".fsh";
			String vsh = folder + name + ".vsh";
			if (this.source.exists(fsh)) {
				String fragment = this.resolveIncludes(fsh);
				String vertex = this.source.exists(vsh) ? this.resolveIncludes(vsh) : null;
				result = new ProgramSource(name, vertex, fragment, this.defines);
				break;
			}
		}

		this.programCache.put(key, result);
		return result;
	}

	public boolean hasDimensionFolder(String folder) {
		return this.source.directoryExists(folder);
	}

	/** Scans every shader file so that all options are known (needed for menus and properties). */
	public Map<String, OptionDef> allOptions() {
		if (!this.scannedAll) {
			this.scannedAll = true;
			for (String path : this.source.listAll("")) {
				String lower = path.toLowerCase();
				if (lower.endsWith(".vsh") || lower.endsWith(".fsh") || lower.endsWith(".gsh") || lower.endsWith(".csh")
					|| lower.endsWith(".glsl") || lower.endsWith(".inc") || lower.endsWith(".h")) {
					this.readProcessed(path);
				}
			}
		}
		return this.options.definitions();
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
