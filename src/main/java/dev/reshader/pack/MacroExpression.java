package dev.reshader.pack;

import java.util.Map;

/**
 * Evaluates the integer expressions of {@code #if} directives in pack property files:
 * integer literals, macro names, {@code defined(X)}, and the usual C operators.
 */
final class MacroExpression {
	private final String s;
	private final Map<String, String> macros;
	private int pos;
	private int depth;

	private MacroExpression(String s, Map<String, String> macros) {
		this.s = s;
		this.macros = macros;
	}

	static boolean evaluate(String expression, Map<String, String> macros) {
		try {
			MacroExpression e = new MacroExpression(expression, macros);
			return e.parseOr() != 0;
		} catch (RuntimeException ex) {
			return false;
		}
	}

	private void skip() {
		while (this.pos < this.s.length() && Character.isWhitespace(this.s.charAt(this.pos))) this.pos++;
	}

	private boolean eat(String op) {
		this.skip();
		if (this.s.startsWith(op, this.pos)) {
			this.pos += op.length();
			return true;
		}
		return false;
	}

	private boolean peek(String op) {
		this.skip();
		return this.s.startsWith(op, this.pos);
	}

	private long parseOr() {
		long v = this.parseAnd();
		while (this.eat("||")) {
			long r = this.parseAnd();
			v = (v != 0 || r != 0) ? 1 : 0;
		}
		return v;
	}

	private long parseAnd() {
		long v = this.parseEquality();
		while (this.eat("&&")) {
			long r = this.parseEquality();
			v = (v != 0 && r != 0) ? 1 : 0;
		}
		return v;
	}

	private long parseEquality() {
		long v = this.parseRelational();
		while (true) {
			if (this.eat("==")) v = v == this.parseRelational() ? 1 : 0;
			else if (this.eat("!=")) v = v != this.parseRelational() ? 1 : 0;
			else return v;
		}
	}

	private long parseRelational() {
		long v = this.parseAdditive();
		while (true) {
			if (this.eat("<=")) v = v <= this.parseAdditive() ? 1 : 0;
			else if (this.eat(">=")) v = v >= this.parseAdditive() ? 1 : 0;
			else if (this.peek("<") && !this.peek("<<")) {
				this.eat("<");
				v = v < this.parseAdditive() ? 1 : 0;
			} else if (this.peek(">") && !this.peek(">>")) {
				this.eat(">");
				v = v > this.parseAdditive() ? 1 : 0;
			} else return v;
		}
	}

	private long parseAdditive() {
		long v = this.parseMultiplicative();
		while (true) {
			if (this.eat("+")) v += this.parseMultiplicative();
			else if (this.peek("-")) {
				this.eat("-");
				v -= this.parseMultiplicative();
			} else return v;
		}
	}

	private long parseMultiplicative() {
		long v = this.parseUnary();
		while (true) {
			if (this.eat("*")) v *= this.parseUnary();
			else if (this.eat("/")) {
				long r = this.parseUnary();
				v = r == 0 ? 0 : v / r;
			} else if (this.eat("%")) {
				long r = this.parseUnary();
				v = r == 0 ? 0 : v % r;
			} else return v;
		}
	}

	private long parseUnary() {
		if (this.peek("!") && !this.peek("!=")) {
			this.eat("!");
			return this.parseUnary() == 0 ? 1 : 0;
		}
		if (this.eat("-")) return -this.parseUnary();
		if (this.eat("+")) return this.parseUnary();
		return this.parsePrimary();
	}

	private long parsePrimary() {
		this.skip();
		if (this.eat("(")) {
			long v = this.parseOr();
			this.eat(")");
			return v;
		}

		int start = this.pos;
		while (this.pos < this.s.length() && (Character.isLetterOrDigit(this.s.charAt(this.pos)) || this.s.charAt(this.pos) == '_' || this.s.charAt(this.pos) == '.')) this.pos++;
		String word = this.s.substring(start, this.pos);
		if (word.isEmpty()) throw new IllegalStateException("unexpected token");

		if (word.equals("defined")) {
			boolean paren = this.eat("(");
			this.skip();
			int ns = this.pos;
			while (this.pos < this.s.length() && (Character.isLetterOrDigit(this.s.charAt(this.pos)) || this.s.charAt(this.pos) == '_')) this.pos++;
			String name = this.s.substring(ns, this.pos);
			if (paren) this.eat(")");
			return this.macros.containsKey(name) ? 1 : 0;
		}

		if (Character.isDigit(word.charAt(0))) return parseNumber(word);

		String value = this.macros.get(word);
		if (value == null) return 0;
		// A switched-on boolean option is a macro without a value; "program.x.enabled=OPTION" tests those.
		if (value.isEmpty()) return 1;
		if (this.depth > 16) return 0;

		MacroExpression nested = new MacroExpression(value, this.macros);
		nested.depth = this.depth + 1;
		return nested.parseOr();
	}

	private static long parseNumber(String word) {
		try {
			if (word.startsWith("0x") || word.startsWith("0X")) return Long.parseLong(word.substring(2), 16);
			if (word.contains(".")) return (long) Double.parseDouble(word);
			return Long.parseLong(word);
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
