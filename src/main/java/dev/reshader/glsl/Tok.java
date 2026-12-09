package dev.reshader.glsl;

/** A lexical token of (preprocessed) GLSL source. */
public final class Tok {
	public enum Kind { IDENT, NUMBER, PUNCT, SPACE, DIRECTIVE }

	public final Kind kind;
	public String text;

	public Tok(Kind kind, String text) {
		this.kind = kind;
		this.text = text;
	}

	public boolean is(String s) {
		return this.text.equals(s);
	}

	public boolean isIdent() {
		return this.kind == Kind.IDENT;
	}

	public boolean isSpace() {
		return this.kind == Kind.SPACE;
	}

	@Override
	public String toString() {
		return this.text;
	}
}
