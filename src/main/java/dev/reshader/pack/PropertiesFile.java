package dev.reshader.pack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parser for OptiFine-style {@code .properties} files, including the C-preprocessor
 * conditionals ({@code #ifdef}, {@code #if}, {@code #else}, ...) packs use inside them.
 */
public final class PropertiesFile {
	private final Map<String, String> values = new LinkedHashMap<>();

	public static PropertiesFile parse(String text, Map<String, String> macros) {
		PropertiesFile file = new PropertiesFile();
		if (text == null) return file;

		Map<String, String> defs = new HashMap<>(macros);
		// Each entry: [0] = this branch active, [1] = some branch already taken, [2] = parent active
		Deque<boolean[]> stack = new ArrayDeque<>();
		boolean active = true;

		String[] lines = text.split("\n", -1);
		StringBuilder logical = new StringBuilder();

		for (int li = 0; li < lines.length; li++) {
			String raw = lines[li];
			String trimmed = raw.trim();

			if (logical.length() == 0 && trimmed.startsWith("#")) {
				String directive = trimmed.substring(1).trim();
				String word = directive.split("[\\s(]", 2)[0];
				String rest = directive.substring(word.length()).trim();
				int comment = rest.indexOf("//");
				if (comment >= 0) rest = rest.substring(0, comment).trim();

				switch (word) {
					case "ifdef" -> {
						boolean cond = active && defs.containsKey(rest);
						stack.push(new boolean[]{cond, cond, active});
						active = cond;
					}
					case "ifndef" -> {
						boolean cond = active && !defs.containsKey(rest);
						stack.push(new boolean[]{cond, cond, active});
						active = cond;
					}
					case "if" -> {
						boolean cond = active && MacroExpression.evaluate(rest, defs);
						stack.push(new boolean[]{cond, cond, active});
						active = cond;
					}
					case "elif" -> {
						if (!stack.isEmpty()) {
							boolean[] top = stack.peek();
							boolean cond = top[2] && !top[1] && MacroExpression.evaluate(rest, defs);
							top[0] = cond;
							top[1] |= cond;
							active = cond;
						}
					}
					case "else" -> {
						if (!stack.isEmpty()) {
							boolean[] top = stack.peek();
							boolean cond = top[2] && !top[1];
							top[0] = cond;
							top[1] = true;
							active = cond;
						}
					}
					case "endif" -> {
						if (!stack.isEmpty()) {
							boolean[] top = stack.pop();
							active = top[2];
						}
					}
					case "define" -> {
						if (active) {
							String[] kv = rest.split("\\s+", 2);
							if (!kv[0].isEmpty()) defs.put(kv[0], kv.length > 1 ? kv[1].trim() : "");
						}
					}
					case "undef" -> {
						if (active) defs.remove(rest);
					}
					default -> {
						// an ordinary comment
					}
				}
				continue;
			}

			if (!active) {
				logical.setLength(0);
				continue;
			}

			if (logical.length() == 0 && (trimmed.isEmpty() || trimmed.startsWith("!"))) continue;

			// Backslash continuation
			String part = logical.length() == 0 ? stripLeading(raw) : stripLeading(raw);
			if (endsWithContinuation(part)) {
				logical.append(part, 0, part.length() - 1);
				continue;
			}

			logical.append(part);
			String line = logical.toString();
			logical.setLength(0);

			int sep = separatorIndex(line);
			if (sep < 0) continue;
			String key = line.substring(0, sep).trim();
			String value = line.substring(sep + 1).trim();
			if (!key.isEmpty()) file.values.put(key, value);
		}

		return file;
	}

	private static String stripLeading(String s) {
		int i = 0;
		while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++;
		return s.substring(i);
	}

	private static boolean endsWithContinuation(String s) {
		int count = 0;
		for (int i = s.length() - 1; i >= 0 && s.charAt(i) == '\\'; i--) count++;
		return (count & 1) == 1;
	}

	private static int separatorIndex(String line) {
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == '=' || c == ':') return i;
		}
		return -1;
	}

	public String get(String key) {
		return this.values.get(key);
	}

	public String get(String key, String fallback) {
		String v = this.values.get(key);
		return v == null ? fallback : v;
	}

	public Map<String, String> all() {
		return this.values;
	}

	/** Entries whose key starts with the prefix, keyed by the remainder. */
	public Map<String, String> withPrefix(String prefix) {
		Map<String, String> out = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : this.values.entrySet()) {
			if (e.getKey().startsWith(prefix)) out.put(e.getKey().substring(prefix.length()), e.getValue());
		}
		return out;
	}
}
