package dev.reshader.pack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds option declarations in shader source and rewrites them with the user's values.
 *
 * <p>Follows the OptiFine conventions: boolean options are {@code #define NAME} lines that may
 * be commented out, value options carry their allowed values in a {@code // [a b c]} comment.
 */
public final class OptionScanner {
	private static final Pattern BOOL_DEFINE = Pattern.compile("^([ \\t]*)(//+[ \\t]*)?#[ \\t]*define[ \\t]+([A-Za-z_][A-Za-z0-9_]*)[ \\t]*(//.*)?$");
	private static final Pattern VALUE_DEFINE = Pattern.compile("^([ \\t]*#[ \\t]*define[ \\t]+)([A-Za-z_][A-Za-z0-9_]*)([ \\t]+)(\\S+)([ \\t]*//(.*))$");
	private static final Pattern CONST = Pattern.compile("^([ \\t]*const[ \\t]+(int|float|bool)[ \\t]+)([A-Za-z_][A-Za-z0-9_]*)([ \\t]*=[ \\t]*)([^;/]+?)([ \\t]*;[ \\t]*(//(.*))?)$");
	private static final Pattern ALLOWED = Pattern.compile("\\[([^\\]]*)\\]");

	private final Map<String, OptionDef> defs = new LinkedHashMap<>();
	private final Map<String, String> overrides;

	public OptionScanner(Map<String, String> overrides) {
		this.overrides = overrides;
	}

	public Map<String, OptionDef> definitions() {
		return this.defs;
	}

	/** Current value of an option: the user's override when valid, the default otherwise. */
	public String valueOf(String name) {
		OptionDef def = this.defs.get(name);
		if (def == null) return null;
		String override = this.overrides.get(name);
		return override != null ? override : def.defaultValue;
	}

	/** Scans the text for options, applying overrides; returns the rewritten text. */
	public String process(String text) {
		if (text.indexOf("#define") < 0 && text.indexOf("const") < 0 && text.indexOf("# define") < 0) return text;

		StringBuilder out = new StringBuilder(text.length() + 64);
		int start = 0;
		int n = text.length();

		while (start <= n) {
			int end = text.indexOf('\n', start);
			if (end < 0) end = n;
			String line = text.substring(start, end);
			out.append(this.processLine(line));
			if (end >= n) break;
			out.append('\n');
			start = end + 1;
		}

		return out.toString();
	}

	private String processLine(String line) {
		if (line.indexOf("define") >= 0) {
			Matcher bool = BOOL_DEFINE.matcher(line);
			if (bool.matches()) {
				String name = bool.group(3);
				boolean enabled = bool.group(2) == null;
				String comment = bool.group(4) == null ? "" : bool.group(4).replaceFirst("^//+", "").trim();
				this.defs.putIfAbsent(name, new OptionDef(name, OptionDef.Kind.BOOLEAN_DEFINE, Boolean.toString(enabled), List.of("true", "false"), comment));

				String override = this.overrides.get(name);
				if (override != null) {
					boolean want = override.equalsIgnoreCase("true");
					if (want != enabled) {
						String tail = bool.group(4) == null ? "" : " " + bool.group(4);
						return bool.group(1) + (want ? "" : "//") + "#define " + name + tail;
					}
				}
				return line;
			}

			Matcher value = VALUE_DEFINE.matcher(line);
			if (value.matches()) {
				String comment = value.group(6);
				Matcher allowed = ALLOWED.matcher(comment);
				if (allowed.find()) {
					String name = value.group(2);
					String current = value.group(4);
					List<String> values = splitValues(allowed.group(1));
					String rest = comment.substring(allowed.end()).trim();
					this.defs.putIfAbsent(name, new OptionDef(name, OptionDef.Kind.VALUE_DEFINE, current, values, rest));

					String override = this.overrides.get(name);
					if (override != null && !override.equals(current)) {
						return value.group(1) + name + value.group(3) + override + value.group(5);
					}
				}
				return line;
			}

			return line;
		}

		if (line.indexOf("const") >= 0) {
			Matcher c = CONST.matcher(line);
			if (c.matches()) {
				String type = c.group(2);
				String name = c.group(3);
				String current = c.group(5).trim();
				String comment = c.group(8) == null ? "" : c.group(8);

				if (type.equals("bool")) {
					if (!current.equals("true") && !current.equals("false")) return line;
					this.defs.putIfAbsent(name, new OptionDef(name, OptionDef.Kind.BOOLEAN_CONST, current, List.of("true", "false"), comment.trim()));
				} else {
					Matcher allowed = ALLOWED.matcher(comment);
					if (!allowed.find()) return line;
					List<String> values = splitValues(allowed.group(1));
					this.defs.putIfAbsent(name, new OptionDef(name, OptionDef.Kind.VALUE_CONST, current, values, comment.substring(allowed.end()).trim()));
				}

				String override = this.overrides.get(name);
				if (override != null && !override.equals(current)) {
					return c.group(1) + name + c.group(4) + override + c.group(6);
				}
			}
		}

		return line;
	}

	private static List<String> splitValues(String list) {
		List<String> out = new ArrayList<>();
		for (String v : Arrays.asList(list.trim().split("\\s+"))) {
			if (!v.isEmpty()) out.add(v);
		}
		return out;
	}
}
