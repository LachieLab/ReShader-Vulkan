package dev.reshader.pack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The pipeline settings a pack makes in {@code shaders.properties}: which programs run, how they
 * blend and test alpha, which parts of the game's own rendering are kept, and so on.
 */
public final class PackDirectives {
	/** Optional pack-format features ReShader implements; packs enable code paths based on them. */
	/** The optional parts of the pack format that ReShader has; a pack is told of those it lists. */
	public static final Set<String> SUPPORTED_FEATURES = Set.of("ENTITY_TRANSLUCENT", "PER_BUFFER_BLENDING", "REVERSED_CULLING", "BLOCK_EMISSION_ATTRIBUTE");

	/** {@code blend.<program>[.<buffer>]}: null factors mean blending is off. */
	public record Blend(String srcColor, String dstColor, String srcAlpha, String dstAlpha) {
		public static final Blend OFF = new Blend(null, null, null, null);

		public boolean enabled() {
			return this.srcColor != null;
		}
	}

	/** {@code alphaTest.<program>}: fragments failing {@code alpha <function> reference} are discarded. */
	public record AlphaTest(String function, float reference) {
		public static final AlphaTest OFF = new AlphaTest("ALWAYS", 0.0f);

		public boolean enabled() {
			return !this.function.equals("ALWAYS");
		}
	}

	/** {@code scale.<program>}: the part of the target a full-screen program draws to. */
	public record Scale(float scale, float offsetX, float offsetY) {
	}

	/** {@code size.buffer.<name>}: an absolute size in pixels, or a size relative to the view. */
	public record BufferSize(float width, float height, boolean relative) {
	}

	private final Map<String, String> values;
	private final Map<String, String> macros;
	private final Map<String, Blend> blends = new HashMap<>();
	private final Map<String, AlphaTest> alphaTests = new HashMap<>();
	private final Map<String, Scale> scales = new HashMap<>();
	private final Map<String, BufferSize> bufferSizes = new HashMap<>();
	private final Map<String, Boolean> flips = new HashMap<>();
	private final Set<String> disabledPrograms = new HashSet<>();

	public PackDirectives(PropertiesFile properties, Map<String, String> macros) {
		this.values = properties.all();
		this.macros = macros;

		for (Map.Entry<String, String> e : this.values.entrySet()) {
			String key = e.getKey();
			String value = e.getValue().trim();

			if (key.startsWith("program.") && key.endsWith(".enabled")) {
				String program = key.substring(8, key.length() - 8);
				if (!MacroExpression.evaluate(value.replace("true", "1").replace("false", "0"), macros)) this.disabledPrograms.add(program);
			} else if (key.startsWith("blend.")) {
				Blend blend = parseBlend(value);
				if (blend != null) this.blends.put(key.substring(6), blend);
			} else if (key.startsWith("alphaTest.")) {
				AlphaTest test = parseAlphaTest(value);
				if (test != null) this.alphaTests.put(key.substring(10), test);
			} else if (key.startsWith("scale.")) {
				float[] v = this.numbers(value);
				if (v.length >= 1) this.scales.put(key.substring(6), new Scale(v[0], v.length >= 3 ? v[1] : 0.0f, v.length >= 3 ? v[2] : 0.0f));
			} else if (key.startsWith("size.buffer.")) {
				String[] parts = value.split("\\s+");
				float[] v = this.numbers(value);
				if (v.length == 2 && v[0] > 0.0f && v[1] > 0.0f) {
					boolean relative = this.resolve(parts[0]).contains(".") || this.resolve(parts[1]).contains(".");
					this.bufferSizes.put(key.substring(12), new BufferSize(v[0], v[1], relative));
				}
			} else if (key.startsWith("flip.")) {
				this.flips.put(key.substring(5), value.equalsIgnoreCase("true"));
			}
		}
	}

	/** Option names may stand in for numbers. */
	private String resolve(String token) {
		String macro = this.macros.get(token);
		return macro == null || macro.isEmpty() ? token : macro.trim();
	}

	private float[] numbers(String value) {
		String[] parts = value.trim().split("\\s+");
		float[] out = new float[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				out[i] = Float.parseFloat(this.resolve(parts[i]));
			} catch (NumberFormatException e) {
				return new float[0];
			}
		}
		return out;
	}

	private static Blend parseBlend(String value) {
		if (value.equalsIgnoreCase("off")) return Blend.OFF;
		String[] parts = value.toUpperCase(Locale.ROOT).split("\\s+");
		if (parts.length == 2) return new Blend(parts[0], parts[1], parts[0], parts[1]);
		if (parts.length == 4) return new Blend(parts[0], parts[1], parts[2], parts[3]);
		return null;
	}

	private static AlphaTest parseAlphaTest(String value) {
		if (value.equalsIgnoreCase("off") || value.equalsIgnoreCase("false")) return AlphaTest.OFF;
		String[] parts = value.split("\\s+");
		if (parts.length != 2) return null;
		try {
			return new AlphaTest(parts[0].toUpperCase(Locale.ROOT), Float.parseFloat(parts[1]));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** The features a pack lists (required or optional) that ReShader implements. */
	public static Set<String> enabledFeatures(PropertiesFile properties) {
		Set<String> enabled = new HashSet<>();
		for (String key : new String[]{"iris.features.required", "iris.features.optional"}) {
			String list = properties.get(key);
			if (list == null) continue;
			for (String feature : list.trim().split("\\s+")) {
				if (SUPPORTED_FEATURES.contains(feature)) enabled.add(feature);
			}
		}
		return enabled;
	}

	/** Required features that are not available. */
	public static Set<String> missingFeatures(PropertiesFile properties) {
		Set<String> missing = new HashSet<>();
		String list = properties.get("iris.features.required");
		if (list != null) {
			for (String feature : list.trim().split("\\s+")) {
				if (!feature.isEmpty() && !SUPPORTED_FEATURES.contains(feature)) missing.add(feature);
			}
		}
		return missing;
	}

	/** Names a feature of the pack format in plain words. */
	public static String describeFeature(String feature) {
		return switch (feature) {
			case "COMPUTE_SHADERS" -> "compute shaders";
			case "CUSTOM_IMAGES" -> "custom images";
			case "SSBO" -> "shader storage buffers";
			case "TESSELLATION_SHADERS" -> "tessellation shaders";
			case "SEPARATE_HARDWARE_SAMPLERS" -> "separate hardware shadow samplers";
			case "HIGHER_SHADOWCOLOR" -> "more than two shadow colour buffers";
			case "FADE_VARIABLE" -> "the chunk fade variable";
			case "CAN_DISABLE_WEATHER" -> "switching the weather off";
			default -> feature.toLowerCase(Locale.ROOT).replace('_', ' ');
		};
	}

	public boolean flag(String key, boolean fallback) {
		String value = this.values.get(key);
		if (value == null) return fallback;
		value = value.trim();
		if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on")) return true;
		if (value.equalsIgnoreCase("false") || value.equalsIgnoreCase("off")) return false;
		return fallback;
	}

	public String value(String key, String fallback) {
		String value = this.values.get(key);
		return value == null ? fallback : value.trim();
	}

	/** Whether the game's own clouds are drawn ({@code clouds=off} hides them). */
	public boolean vanillaClouds() {
		return !this.value("clouds", "default").equalsIgnoreCase("off");
	}

	public boolean sun() {
		return this.flag("sun", true);
	}

	public boolean moon() {
		return this.flag("moon", true);
	}

	/** @param name the program name, with its dimension folder when it has one ("world0/composite3") */
	/** Whether a program is switched on; switches name a program together with its dimension folder. */
	public boolean programEnabled(String dimensionFolder, String name) {
		boolean root = dimensionFolder == null || dimensionFolder.isEmpty();
		return !this.disabledPrograms.contains(root ? name : dimensionFolder + "/" + name);
	}

	/** The blend override for a buffer of a program, the program's own override, or null. */
	public Blend blend(String program, String buffer) {
		Blend specific = buffer == null ? null : this.blends.get(program + "." + buffer);
		return specific != null ? specific : this.blends.get(program);
	}

	public AlphaTest alphaTest(String program) {
		return this.alphaTests.get(program);
	}

	public Scale scale(String program) {
		return this.scales.get(program);
	}

	public BufferSize bufferSize(String buffer) {
		return this.bufferSizes.get(buffer);
	}

	public Boolean flip(String program, String buffer) {
		return this.flips.get(program + "." + buffer);
	}
}
