package dev.reshader.glsl;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The C preprocessor, as far as shader packs use it: object-like and function-like macros with
 * {@code #} and {@code ##}, conditional groups with integer expressions, {@code #undef} and
 * {@code #error}.
 *
 * <p>Packs are written against a complete preprocessor that runs before any GLSL compiler sees
 * the source, and they use all of it - names pasted together and then tested in {@code #if},
 * for one. GLSL compilers implement only a part, so the whole job is done here and the compiler
 * gets source without macros or conditionals.
 *
 * <p>The output keeps the line structure of the input: every source line produces one output
 * line, so a compiler's line numbers still point into the pack's (include-expanded) source.
 * {@code #pragma} lines are passed on; {@code #version}, {@code #extension} and {@code #line}
 * are dropped, as the caller decides what the translated shader declares.
 */
public final class Preprocessor {
	private static final byte IDENT = 0;
	private static final byte NUMBER = 1;
	private static final byte PUNCT = 2;
	private static final byte STRING = 3;
	/** Stands in for an empty macro argument next to {@code ##}. */
	private static final byte PLACEMARKER = 4;

	private static final class PTok {
		final byte type;
		final String text;
		/** Whether white space came before the token. */
		boolean space;
		/** Which replacement the token came from; tokens of different origins are kept apart. */
		int origin;
		/** The macros that must not be expanded again in this token. */
		Hide hide;

		PTok(byte type, String text, boolean space) {
			this.type = type;
			this.text = text;
			this.space = space;
		}

		PTok copy() {
			PTok t = new PTok(this.type, this.text, this.space);
			t.origin = this.origin;
			t.hide = this.hide;
			return t;
		}

		boolean is(String punct) {
			return this.type == PUNCT && this.text.equals(punct);
		}
	}

	/** An immutable set of macro names as a linked list; the sets stay very small. */
	private record Hide(String name, Hide next) {
		static boolean contains(Hide set, String name) {
			for (Hide h = set; h != null; h = h.next) {
				if (h.name.equals(name)) return true;
			}
			return false;
		}

		static Hide union(Hide a, Hide b) {
			if (a == null || a == b) return b;
			Hide result = b;
			for (Hide h = a; h != null; h = h.next) {
				if (!contains(b, h.name)) result = new Hide(h.name, result);
			}
			return result;
		}
	}

	private static final class Macro {
		final String name;
		/** Parameter names; null for an object-like macro. */
		final List<String> params;
		final boolean variadic;
		final PTok[] body;
		/** {@code __LINE__}: replaced by the current line number. */
		final boolean line;

		Macro(String name, List<String> params, boolean variadic, PTok[] body, boolean line) {
			this.name = name;
			this.params = params;
			this.variadic = variadic;
			this.body = body;
			this.line = line;
		}

		int param(PTok t) {
			if (this.params == null || t.type != IDENT) return -1;
			return this.params.indexOf(t.text);
		}
	}

	private static final class Cond {
		final boolean parentActive;
		/** Whether one of the groups so far was chosen. */
		boolean taken;
		boolean active;

		Cond(boolean parentActive, boolean active) {
			this.parentActive = parentActive;
			this.taken = active || !parentActive;
			this.active = active;
		}
	}

	private final String name;
	private final String src;
	private final Map<String, Macro> macros = new HashMap<>();
	/** First characters of the defined macro names, to skip most identifiers without a lookup. */
	private final boolean[] macroStart = new boolean[128];
	private final ArrayList<Cond> conds = new ArrayList<>();
	private final StringBuilder out;
	private final StringBuilder lineBuf = new StringBuilder();

	private int pos;
	/** Physical line breaks swallowed by the logical line read last (continuations, comments). */
	private int extraLines;
	private String peeked;
	private int peekedExtra;
	private boolean hasPeeked;

	/** Number of the line being processed, counting from one. */
	private int lineNumber;
	/** Line breaks owed to the output for lines that were joined to the current one. */
	private int owedLines;
	private boolean active = true;
	private int origins;

	// state of the expression parser
	private List<PTok> expr;
	private int exprPos;

	private Preprocessor(String name, String source, Map<String, String> defines, int version) {
		this.name = name;
		this.src = source.indexOf('\r') < 0 ? source : source.replace("\r\n", "\n").replace('\r', '\n');
		this.out = new StringBuilder(this.src.length());

		for (Map.Entry<String, String> e : defines.entrySet()) {
			this.define(e.getKey(), null, false, tokenize(e.getValue(), 0), false);
		}

		this.define("__VERSION__", null, false, tokenize(Integer.toString(version), 0), false);
		this.define("__FILE__", null, false, tokenize("0", 0), false);
		this.define("__LINE__", null, false, new ArrayList<>(), true);
	}

	/**
	 * @param name    what to call the source in error messages
	 * @param defines macros defined before the first line (name to replacement text)
	 * @param version the value of {@code __VERSION__}
	 * @throws TranslateException for an {@code #error} in live code or a directive that cannot be understood
	 */
	public static String run(String name, String source, Map<String, String> defines, int version) {
		return new Preprocessor(name, source, defines, version).process();
	}

	private String process() {
		this.lineNumber = 1;

		while (true) {
			String line = this.readLine();
			if (line == null) break;
			int extra = this.extraLines;
			this.owedLines = 0;

			int start = 0;
			int n = line.length();
			while (start < n && isSpace(line.charAt(start))) start++;

			if (start < n && line.charAt(start) == '#') {
				this.directive(line, start + 1);
			} else if (this.active && start < n) {
				this.text(line, start);
			}

			this.out.append('\n');
			for (int i = extra + this.owedLines; i > 0; i--) this.out.append('\n');
			this.lineNumber += 1 + extra + this.owedLines;
		}

		return this.out.toString();
	}

	// ------------------------------------------------------------------ lines

	/** Reads a logical line: continuation lines joined, each comment replaced by a space. */
	private String readLine() {
		if (this.hasPeeked) {
			this.hasPeeked = false;
			this.extraLines = this.peekedExtra;
			return this.peeked;
		}

		String s = this.src;
		int n = s.length();
		if (this.pos >= n) return null;

		int start = this.pos;
		int end = s.indexOf('\n', start);
		if (end < 0) end = n;

		boolean plain = true;
		for (int i = start; i < end; i++) {
			char c = s.charAt(i);
			if (c == '/' || c == '\\') {
				plain = false;
				break;
			}
		}

		if (plain) {
			this.pos = end + 1;
			this.extraLines = 0;
			return s.substring(start, end);
		}

		StringBuilder sb = this.lineBuf;
		sb.setLength(0);
		int extra = 0;
		int i = start;

		while (i < n) {
			char c = s.charAt(i);

			if (c == '\n') {
				i++;
				break;
			}

			if (c == '\\' && i + 1 < n && s.charAt(i + 1) == '\n') {
				i += 2;
				extra++;
				continue;
			}

			if (c == '/' && i + 1 < n) {
				char d = s.charAt(i + 1);

				if (d == '/') {
					i += 2;
					while (i < n && s.charAt(i) != '\n') {
						if (s.charAt(i) == '\\' && i + 1 < n && s.charAt(i + 1) == '\n') {
							i += 2;
							extra++;
						} else {
							i++;
						}
					}
					continue;
				}

				if (d == '*') {
					int close = s.indexOf("*/", i + 2);
					int stop = close < 0 ? n : close + 2;
					for (int k = i; k < stop; k++) {
						if (s.charAt(k) == '\n') extra++;
					}
					sb.append(' ');
					i = stop;
					continue;
				}
			}

			sb.append(c);
			i++;
		}

		this.pos = i;
		this.extraLines = extra;
		return sb.toString();
	}

	/** Appends the next line's tokens to a macro call that is not complete yet. */
	private boolean pull(ArrayDeque<PTok> in) {
		String line = this.readLine();
		if (line == null) return false;

		int start = 0;
		int n = line.length();
		while (start < n && isSpace(line.charAt(start))) start++;

		if (start < n && line.charAt(start) == '#') {
			this.peeked = line;
			this.peekedExtra = this.extraLines;
			this.hasPeeked = true;
			return false;
		}

		this.owedLines += 1 + this.extraLines;
		ArrayList<PTok> toks = tokenize(line, start);
		if (!toks.isEmpty()) toks.get(0).space = true;
		in.addAll(toks);
		return true;
	}

	private void text(String line, int start) {
		if (!this.mentionsMacro(line, start)) {
			this.out.append(line);
			return;
		}

		ArrayDeque<PTok> in = new ArrayDeque<>(tokenize(line, start));
		List<PTok> result = this.expand(in, true, false);
		this.out.append(line, 0, start);

		PTok prev = null;
		for (PTok t : result) {
			if (prev != null && (t.space || t.origin != prev.origin)) this.out.append(' ');
			this.out.append(t.text);
			prev = t;
		}
	}

	private boolean mentionsMacro(String line, int start) {
		int n = line.length();
		int i = start;

		while (i < n) {
			char c = line.charAt(i);

			if (isIdentStart(c)) {
				int s = i++;
				while (i < n && isIdentPart(line.charAt(i))) i++;
				if (c < 128 && this.macroStart[c] && this.macros.containsKey(line.substring(s, i))) return true;
			} else if (c >= '0' && c <= '9') {
				i++;
				while (i < n && (isIdentPart(line.charAt(i)) || line.charAt(i) == '.')) i++;
			} else {
				i++;
			}
		}

		return false;
	}

	// ------------------------------------------------------------------ directives

	private void directive(String line, int at) {
		int n = line.length();
		int i = at;
		while (i < n && isSpace(line.charAt(i))) i++;
		int s = i;
		while (i < n && isIdentPart(line.charAt(i))) i++;
		String what = line.substring(s, i);

		switch (what) {
			case "if", "ifdef", "ifndef" -> {
				boolean value = false;
				if (this.active) {
					if (what.equals("if")) {
						value = this.condition(line, i);
					} else {
						ArrayList<PTok> toks = tokenize(line, i);
						if (toks.isEmpty() || toks.get(0).type != IDENT) throw this.error("#" + what + " without a name");
						value = this.macros.containsKey(toks.get(0).text) == what.equals("ifdef");
					}
				}
				this.conds.add(new Cond(this.active, value));
				this.active = value;
			}
			case "elif" -> {
				if (this.conds.isEmpty()) return;
				Cond c = this.conds.get(this.conds.size() - 1);
				if (c.taken) {
					c.active = false;
				} else {
					c.active = this.condition(line, i);
					c.taken = c.active;
				}
				this.active = c.active;
			}
			case "else" -> {
				if (this.conds.isEmpty()) return;
				Cond c = this.conds.get(this.conds.size() - 1);
				c.active = !c.taken;
				c.taken = true;
				this.active = c.active;
			}
			case "endif" -> {
				if (this.conds.isEmpty()) return;
				Cond c = this.conds.remove(this.conds.size() - 1);
				this.active = c.parentActive;
			}
			case "define" -> {
				if (this.active) this.defineFrom(line, i);
			}
			case "undef" -> {
				if (!this.active) return;
				ArrayList<PTok> toks = tokenize(line, i);
				if (!toks.isEmpty()) this.macros.remove(toks.get(0).text);
			}
			case "error" -> {
				if (this.active) throw this.error("#error" + line.substring(i));
			}
			case "pragma" -> {
				if (this.active) this.out.append(line);
			}
			default -> {
				// #version, #extension, #line, the empty directive and anything unknown: nothing to do
			}
		}
	}

	private void defineFrom(String line, int at) {
		ArrayList<PTok> toks = tokenize(line, at);
		if (toks.isEmpty() || toks.get(0).type != IDENT) throw this.error("#define without a name");
		String macro = toks.get(0).text;

		List<String> params = null;
		boolean variadic = false;
		int body = 1;

		if (toks.size() > 1 && toks.get(1).is("(") && !toks.get(1).space) {
			params = new ArrayList<>();
			int i = 2;

			while (true) {
				if (i >= toks.size()) throw this.error("#define " + macro + ": the parameter list is not closed");
				PTok t = toks.get(i++);
				if (t.is(")")) break;
				if (t.is(",")) continue;

				if (t.type == IDENT) {
					params.add(t.text);
				} else if (t.is(".") && i + 1 < toks.size() && toks.get(i).is(".") && toks.get(i + 1).is(".")) {
					i += 2;
					params.add("__VA_ARGS__");
					variadic = true;
				} else {
					throw this.error("#define " + macro + ": unexpected '" + t.text + "' in the parameter list");
				}
			}

			body = i;
		}

		this.define(macro, params, variadic, toks.subList(body, toks.size()), false);
	}

	private void define(String macro, List<String> params, boolean variadic, List<PTok> body, boolean line) {
		PTok[] tokens = body.toArray(new PTok[0]);
		if (tokens.length > 0) tokens[0].space = false;
		this.macros.put(macro, new Macro(macro, params, variadic, tokens, line));
		char c = macro.isEmpty() ? 0 : macro.charAt(0);
		if (c < 128) this.macroStart[c] = true;
	}

	private TranslateException error(String message) {
		return new TranslateException(this.name + ":" + this.lineNumber + ": " + message);
	}

	// ------------------------------------------------------------------ macro expansion

	/**
	 * Replaces the macros in a token sequence. Replacements go back to the front of the input
	 * and are scanned again, together with what follows them.
	 *
	 * @param canPull   whether a macro call may continue on the following source lines
	 * @param condition whether this is an {@code #if} expression, where the operand of
	 *                  {@code defined} is a name and not something to replace
	 */
	private List<PTok> expand(ArrayDeque<PTok> in, boolean canPull, boolean condition) {
		ArrayList<PTok> result = new ArrayList<>();

		while (true) {
			PTok t = in.pollFirst();
			if (t == null) break;

			if (t.type != IDENT) {
				result.add(t);
				continue;
			}

			if (condition && t.text.equals("defined")) {
				result.add(t);
				PTok next = in.peekFirst();
				if (next != null && next.is("(")) {
					result.add(in.pollFirst());
					next = in.peekFirst();
				}
				if (next != null && next.type == IDENT) result.add(in.pollFirst());
				continue;
			}

			Macro m = this.macros.get(t.text);
			if (m == null || Hide.contains(t.hide, m.name)) {
				result.add(t);
				continue;
			}

			if (m.line) {
				PTok number = new PTok(NUMBER, Integer.toString(this.lineNumber), t.space);
				number.origin = ++this.origins;
				result.add(number);
				continue;
			}

			if (m.params == null) {
				pushFront(in, this.substitute(m, null, t));
				continue;
			}

			while (in.isEmpty() && canPull && this.pull(in)) {
				// a call's arguments may start on a later line
			}

			PTok open = in.peekFirst();
			if (open == null || !open.is("(")) {
				result.add(t);
				continue;
			}

			ArrayList<PTok> consumed = new ArrayList<>();
			consumed.add(in.pollFirst());
			List<List<PTok>> args = new ArrayList<>();
			ArrayList<PTok> current = new ArrayList<>();
			int depth = 0;
			boolean closed = false;

			while (true) {
				while (in.isEmpty() && canPull && this.pull(in)) {
					// and may go on over several lines
				}

				PTok a = in.pollFirst();
				if (a == null) break;
				consumed.add(a);

				if (a.type == PUNCT) {
					if (a.text.equals("(")) {
						depth++;
					} else if (a.text.equals(")")) {
						if (depth == 0) {
							closed = true;
							break;
						}
						depth--;
					} else if (depth == 0 && a.text.equals(",") && !(m.variadic && args.size() == m.params.size() - 1)) {
						args.add(current);
						current = new ArrayList<>();
						continue;
					}
				}

				current.add(a);
			}

			if (!closed) {
				// Cut off by a directive or the end of the source: leave the text as it is.
				result.add(t);
				result.addAll(consumed);
				continue;
			}

			args.add(current);
			int wanted = m.params.size();
			if (wanted == 0 && args.size() == 1 && current.isEmpty()) args.clear();
			if (m.variadic && args.size() == wanted - 1) args.add(new ArrayList<>());

			if (args.size() != wanted) {
				throw this.error("macro " + m.name + " takes " + wanted + " argument" + (wanted == 1 ? "" : "s") + ", but is given " + args.size());
			}

			pushFront(in, this.substitute(m, args, t));
		}

		return result;
	}

	private static void pushFront(ArrayDeque<PTok> in, List<PTok> tokens) {
		for (int i = tokens.size() - 1; i >= 0; i--) in.addFirst(tokens.get(i));
	}

	/** Builds the replacement of one macro use: arguments inserted, {@code #} and {@code ##} applied. */
	private List<PTok> substitute(Macro m, List<List<PTok>> args, PTok at) {
		int origin = ++this.origins;
		Hide hide = new Hide(m.name, at.hide);
		PTok[] body = m.body;
		ArrayList<PTok> result = new ArrayList<>(body.length + 4);
		@SuppressWarnings("unchecked")
		List<PTok>[] expanded = args == null ? null : new List[args.size()];

		for (int i = 0; i < body.length; i++) {
			PTok t = body[i];

			if (t.is("##") && !result.isEmpty() && i + 1 < body.length) {
				PTok right = body[++i];
				PTok left = result.remove(result.size() - 1);
				int p = m.param(right);

				if (p < 0) {
					this.paste(left, right, origin, result);
				} else {
					List<PTok> raw = args.get(p);
					if (raw.isEmpty()) {
						result.add(left);
					} else {
						this.paste(left, raw.get(0), origin, result);
						for (int k = 1; k < raw.size(); k++) result.add(raw.get(k).copy());
					}
				}
				continue;
			}

			if (args != null && t.is("#") && i + 1 < body.length && m.param(body[i + 1]) >= 0) {
				StringBuilder sb = new StringBuilder("\"");
				List<PTok> raw = args.get(m.param(body[++i]));
				for (int k = 0; k < raw.size(); k++) {
					if (k > 0 && raw.get(k).space) sb.append(' ');
					sb.append(raw.get(k).text);
				}
				PTok string = new PTok(STRING, sb.append('"').toString(), t.space);
				string.origin = origin;
				result.add(string);
				continue;
			}

			int p = m.param(t);

			if (p < 0) {
				PTok c = t.copy();
				c.origin = origin;
				result.add(c);
				continue;
			}

			List<PTok> value;
			boolean pasted = i + 2 < body.length && body[i + 1].is("##");

			if (pasted) {
				// The operands of ## are used as written.
				value = args.get(p);
				if (value.isEmpty()) {
					PTok mark = new PTok(PLACEMARKER, "", t.space);
					mark.origin = origin;
					result.add(mark);
					continue;
				}
			} else {
				if (expanded[p] == null) {
					ArrayDeque<PTok> in = new ArrayDeque<>(args.get(p).size());
					for (PTok a : args.get(p)) in.add(a.copy());
					expanded[p] = this.expand(in, false, false);
				}
				value = expanded[p];
			}

			for (int k = 0; k < value.size(); k++) {
				PTok c = value.get(k).copy();
				if (k == 0) c.space = t.space;
				result.add(c);
			}
		}

		int kept = 0;
		for (PTok t : result) {
			if (t.type == PLACEMARKER) continue;
			t.hide = Hide.union(t.hide, hide);
			result.set(kept++, t);
		}
		while (result.size() > kept) result.remove(result.size() - 1);

		if (!result.isEmpty()) result.get(0).space = at.space;
		return result;
	}

	private void paste(PTok left, PTok right, int origin, List<PTok> result) {
		if (left.type == PLACEMARKER) {
			PTok c = right.copy();
			c.space = left.space;
			c.origin = origin;
			c.hide = null;
			result.add(c);
			return;
		}

		ArrayList<PTok> joined = tokenize(left.text + right.text, 0);
		for (int k = 0; k < joined.size(); k++) {
			PTok t = joined.get(k);
			t.space = k == 0 && left.space;
			t.origin = origin;
			result.add(t);
		}
	}

	// ------------------------------------------------------------------ #if expressions

	/**
	 * Whether the condition of an {@code #if} holds. Packs are not always careful with these: a
	 * name that stands for nothing where a number belongs, a parenthesis left open. The loaders
	 * packs are written for read on regardless, with nought for whatever is missing or makes no
	 * sense, and so there are packs that only work when read like that.
	 */
	private boolean condition(String line, int at) {
		try {
			this.expr = this.expand(new ArrayDeque<>(tokenize(line, at)), false, true);
			this.exprPos = 0;
			return this.binary(0) != 0;
		} catch (TranslateException e) {
			return false;
		} finally {
			this.expr = null;
		}
	}

	private PTok peek() {
		return this.exprPos < this.expr.size() ? this.expr.get(this.exprPos) : null;
	}

	private static int precedence(String op) {
		return switch (op) {
			case "||" -> 1;
			case "&&" -> 2;
			case "|" -> 3;
			case "^" -> 4;
			case "&" -> 5;
			case "==", "!=" -> 6;
			case "<", "<=", ">", ">=" -> 7;
			case "<<", ">>" -> 8;
			case "+", "-" -> 9;
			case "*", "/", "%" -> 10;
			default -> -1;
		};
	}

	private long binary(int minPrecedence) {
		long left = this.unary();

		while (true) {
			PTok op = this.peek();
			if (op == null || op.type != PUNCT) return left;

			if (op.is("?") && minPrecedence == 0) {
				this.exprPos++;
				long yes = this.binary(0);
				PTok colon = this.peek();
				if (colon == null || !colon.is(":")) throw this.error("#if: ':' expected");
				this.exprPos++;
				long no = this.binary(0);
				left = left != 0 ? yes : no;
				continue;
			}

			int precedence = precedence(op.text);
			if (precedence < 0 || precedence < minPrecedence) return left;
			this.exprPos++;
			long right = this.binary(precedence + 1);

			left = switch (op.text) {
				case "||" -> (left != 0 || right != 0) ? 1 : 0;
				case "&&" -> (left != 0 && right != 0) ? 1 : 0;
				case "|" -> left | right;
				case "^" -> left ^ right;
				case "&" -> left & right;
				case "==" -> left == right ? 1 : 0;
				case "!=" -> left != right ? 1 : 0;
				case "<" -> left < right ? 1 : 0;
				case "<=" -> left <= right ? 1 : 0;
				case ">" -> left > right ? 1 : 0;
				case ">=" -> left >= right ? 1 : 0;
				case "<<" -> left << right;
				case ">>" -> left >> right;
				case "+" -> left + right;
				case "-" -> left - right;
				case "*" -> left * right;
				case "/" -> right == 0 ? 0 : left / right;
				default -> right == 0 ? 0 : left % right;
			};
		}
	}

	private long unary() {
		PTok t = this.peek();
		// Nothing where a value belongs: a macro that stands for nothing, as a rule.
		if (t == null) return 0;
		this.exprPos++;

		if (t.type == NUMBER) return this.number(t.text);

		if (t.type == IDENT) {
			if (!t.text.equals("defined")) return 0;

			PTok next = this.peek();
			boolean parenthesis = next != null && next.is("(");
			if (parenthesis) {
				this.exprPos++;
				next = this.peek();
			}

			if (next == null || next.type != IDENT) return 0;
			this.exprPos++;

			if (parenthesis) {
				PTok close = this.peek();
				if (close == null || !close.is(")")) return 0;
				this.exprPos++;
			}

			return this.macros.containsKey(next.text) ? 1 : 0;
		}

		if (t.type == PUNCT) {
			switch (t.text) {
				case "!":
					return this.unary() == 0 ? 1 : 0;
				case "-":
					return -this.unary();
				case "+":
					return this.unary();
				case "~":
					return ~this.unary();
				case "(": {
					long value = this.binary(0);
					PTok close = this.peek();
					if (close == null || !close.is(")")) return 0;
					this.exprPos++;
					return value;
				}
				default:
					break;
			}
		}

		// Not a value; what follows may still be an operator to go on with.
		this.exprPos--;
		return 0;
	}

	private long number(String text) {
		String s = text;
		while (!s.isEmpty() && "uUlL".indexOf(s.charAt(s.length() - 1)) >= 0) s = s.substring(0, s.length() - 1);

		try {
			if (s.startsWith("0x") || s.startsWith("0X")) return Long.parseUnsignedLong(s.substring(2), 16);
			if (s.indexOf('.') >= 0 || s.indexOf('e') >= 0 || s.indexOf('E') >= 0) {
				// Not an integer; what packs mean by it is its whole part.
				String digits = s.endsWith("f") || s.endsWith("F") ? s.substring(0, s.length() - 1) : s;
				return (long) Double.parseDouble(digits);
			}
			if (s.length() > 1 && s.charAt(0) == '0') return Long.parseLong(s, 8);
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			throw this.error("#if: '" + text + "' is not a number");
		}
	}

	// ------------------------------------------------------------------ tokens

	private static boolean isSpace(char c) {
		return c == ' ' || c == '\t' || c == '\f' || c == 0x0B;
	}

	private static boolean isIdentStart(char c) {
		return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
	}

	private static boolean isIdentPart(char c) {
		return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || (c >= '0' && c <= '9');
	}

	private static ArrayList<PTok> tokenize(String s, int from) {
		ArrayList<PTok> toks = new ArrayList<>();
		int n = s.length();
		int i = from;
		boolean space = false;

		while (i < n) {
			char c = s.charAt(i);

			if (isSpace(c)) {
				space = true;
				i++;
				continue;
			}

			int start = i;
			byte type;

			if (isIdentStart(c)) {
				i++;
				while (i < n && isIdentPart(s.charAt(i))) i++;
				type = IDENT;
			} else if ((c >= '0' && c <= '9') || (c == '.' && i + 1 < n && s.charAt(i + 1) >= '0' && s.charAt(i + 1) <= '9')) {
				boolean hex = c == '0' && i + 1 < n && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X');
				i++;

				while (i < n) {
					char d = s.charAt(i);
					if (isIdentPart(d) || d == '.') {
						i++;
					} else if ((d == '+' || d == '-') && !hex && (s.charAt(i - 1) == 'e' || s.charAt(i - 1) == 'E')) {
						i++;
					} else {
						break;
					}
				}

				type = NUMBER;
			} else if (c == '"') {
				i++;
				while (i < n && s.charAt(i) != '"') i++;
				if (i < n) i++;
				type = STRING;
			} else {
				i++;
				if (i < n) {
					char d = s.charAt(i);
					boolean pair = switch (c) {
						case '#' -> d == '#';
						case '<' -> d == '<' || d == '=';
						case '>' -> d == '>' || d == '=';
						case '=', '!' -> d == '=';
						case '&' -> d == '&';
						case '|' -> d == '|';
						default -> false;
					};
					if (pair) i++;
				}
				type = PUNCT;
			}

			toks.add(new PTok(type, s.substring(start, i), space));
			space = false;
		}

		return toks;
	}
}
