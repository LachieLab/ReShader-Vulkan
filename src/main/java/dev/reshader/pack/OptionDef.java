package dev.reshader.pack;

import java.util.List;

/** A user-configurable option discovered in a pack's shader sources. */
public final class OptionDef {
	public enum Kind {
		/** {@code #define NAME} toggled by commenting the line out. */
		BOOLEAN_DEFINE,
		/** {@code #define NAME value // [a b c]}. */
		VALUE_DEFINE,
		/** {@code const bool NAME = true;}. */
		BOOLEAN_CONST,
		/** {@code const float NAME = value; // [a b c]}. */
		VALUE_CONST
	}

	public final String name;
	public final Kind kind;
	public final String defaultValue;
	public final List<String> allowedValues;
	public final String comment;

	public OptionDef(String name, Kind kind, String defaultValue, List<String> allowedValues, String comment) {
		this.name = name;
		this.kind = kind;
		this.defaultValue = defaultValue;
		this.allowedValues = allowedValues;
		this.comment = comment;
	}

	public boolean isBoolean() {
		return this.kind == Kind.BOOLEAN_DEFINE || this.kind == Kind.BOOLEAN_CONST;
	}
}
