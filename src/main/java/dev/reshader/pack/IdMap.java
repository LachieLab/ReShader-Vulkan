package dev.reshader.pack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The contents of {@code block.properties}, {@code item.properties} or {@code entity.properties}:
 * numeric ids packs assign to named game objects, e.g.
 * {@code block.10001 = minecraft:oak_leaves grass_block:snowy=true}.
 */
public final class IdMap {
	/** One name of an entry. Properties are only used by blocks. */
	public record Matcher(int id, String namespace, String path, Map<String, String> properties) {
	}

	private final List<Matcher> matchers = new ArrayList<>();

	public static IdMap parse(PropertiesFile file, String prefix) {
		IdMap map = new IdMap();
		if (file == null) return map;

		for (Map.Entry<String, String> e : file.withPrefix(prefix + ".").entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey().trim());
			} catch (NumberFormatException ex) {
				continue;
			}
			for (String token : e.getValue().trim().split("\\s+")) {
				if (token.isEmpty()) continue;
				Matcher matcher = parseToken(id, token);
				if (matcher != null) map.matchers.add(matcher);
			}
		}
		return map;
	}

	private static Matcher parseToken(int id, String token) {
		String[] parts = token.split(":");
		List<String> name = new ArrayList<>(2);
		Map<String, String> properties = new LinkedHashMap<>();
		for (String part : parts) {
			int eq = part.indexOf('=');
			if (eq >= 0) {
				properties.put(part.substring(0, eq), part.substring(eq + 1));
			} else if (properties.isEmpty()) {
				name.add(part);
			} else {
				return null;
			}
		}
		if (name.size() == 1) return new Matcher(id, "minecraft", name.get(0), properties);
		if (name.size() == 2) return new Matcher(id, name.get(0), name.get(1), properties);
		return null;
	}

	public List<Matcher> matchers() {
		return this.matchers;
	}

	public boolean isEmpty() {
		return this.matchers.isEmpty();
	}
}
