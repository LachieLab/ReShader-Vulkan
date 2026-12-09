package dev.reshader.glsl;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A parsed global variable declaration: qualifiers, type and one or more declarators. */
public final class Decl {
	public static final class Declarator {
		public String name;
		/** Tokens between the brackets of an array specifier, or null when not an array. */
		public String arraySize;
		/** Initialiser expression text (without the '='), or null. */
		public String init;
	}

	public final Set<String> qualifiers = new LinkedHashSet<>();
	/** Raw text inside layout(...), or null. */
	public String layout;
	public String type;
	/** Array specifier attached to the type (e.g. "float[3] x"), or null. */
	public String typeArray;
	public final List<Declarator> declarators = new ArrayList<>();

	public boolean has(String qualifier) {
		return this.qualifiers.contains(qualifier);
	}

	/** Explicit layout(location = N), or -1. */
	public int layoutLocation() {
		if (this.layout == null) return -1;
		for (String part : this.layout.split(",")) {
			String[] kv = part.split("=");
			if (kv.length == 2 && kv[0].trim().equals("location")) {
				try {
					return Integer.parseInt(kv[1].trim());
				} catch (NumberFormatException e) {
					return -1;
				}
			}
		}
		return -1;
	}
}
