package dev.reshader.glsl;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits a token stream into top-level items (directives, declarations, function definitions)
 * and parses variable declarations. This is not a full GLSL parser: it understands just enough
 * structure to find and rewrite global declarations, which is all the translator needs.
 */
public final class GlobalParser {
	public enum Kind { DIRECTIVE, DECLARATION, FUNCTION, SPACE }

	public static final class Item {
		public final Kind kind;
		public final List<Tok> toks;
		/** Parsed declaration for DECLARATION items that are plain variable declarations. */
		public Decl decl;
		/** Function name for FUNCTION items. */
		public String functionName;
		/** The struct a DECLARATION item defines, once the translator has looked at it. */
		public String structName;
		/** When true the item is omitted from the output. */
		public boolean removed;

		Item(Kind kind, List<Tok> toks) {
			this.kind = kind;
			this.toks = toks;
		}
	}

	private static final Set<String> QUALIFIERS = Set.of(
		"uniform", "attribute", "varying", "in", "out", "inout", "const", "flat", "smooth", "noperspective",
		"centroid", "invariant", "precise", "highp", "mediump", "lowp", "sample", "patch", "buffer",
		"readonly", "writeonly", "coherent", "volatile", "restrict"
	);

	private GlobalParser() {
	}

	public static List<Item> split(List<Tok> toks) {
		List<Item> items = new ArrayList<>();
		int n = toks.size();
		int i = 0;

		while (i < n) {
			Tok t = toks.get(i);

			if (t.kind == Tok.Kind.SPACE) {
				int s = i;
				while (i < n && toks.get(i).kind == Tok.Kind.SPACE) i++;
				items.add(new Item(Kind.SPACE, new ArrayList<>(toks.subList(s, i))));
				continue;
			}

			if (t.kind == Tok.Kind.DIRECTIVE) {
				List<Tok> one = new ArrayList<>(1);
				one.add(t);
				items.add(new Item(Kind.DIRECTIVE, one));
				i++;
				continue;
			}

			// A statement: runs to ';' at depth 0, or to the closing brace of a function body.
			int s = i;
			int depth = 0;
			boolean sawAssign = false;
			boolean sawStruct = false;
			boolean isFunction = false;
			Tok prevSolid = null;
			boolean blockDecl = false;
			int end = -1;

			while (i < n) {
				Tok c = toks.get(i);
				if (c.kind == Tok.Kind.DIRECTIVE) {
					// Directives inside a statement (e.g. #line) are dropped from the statement's tokens.
					c.text = "";
					i++;
					continue;
				}

				if (c.kind == Tok.Kind.PUNCT) {
					String x = c.text;
					if (x.equals("(") || x.equals("[")) {
						depth++;
					} else if (x.equals(")") || x.equals("]")) {
						depth--;
					} else if (x.equals("{")) {
						if (depth == 0) {
							// function body unless this is a struct/interface block/initialiser list
							isFunction = prevSolid != null && prevSolid.is(")") && !sawAssign && !sawStruct;
							blockDecl = !isFunction;
						}
						depth++;
					} else if (x.equals("}")) {
						depth--;
						if (depth == 0 && isFunction) {
							end = i + 1;
							break;
						}
					} else if (x.equals("=") && depth == 0) {
						sawAssign = true;
					} else if (x.equals(";") && depth == 0) {
						end = i + 1;
						break;
					}
				} else if (c.kind == Tok.Kind.IDENT && depth == 0 && c.text.equals("struct")) {
					sawStruct = true;
				}

				if (c.kind != Tok.Kind.SPACE) prevSolid = c;
				i++;
			}

			if (end < 0) end = n;
			i = end;
			// A semicolon on its own, as is left behind a macro that wrote out a whole function:
			// compilers for the desktop let it pass, the one used here does not.
			if (end == s + 1 && t.is(";")) continue;
			List<Tok> body = new ArrayList<>(toks.subList(s, end));
			Item item = new Item(isFunction ? Kind.FUNCTION : Kind.DECLARATION, body);

			if (isFunction) {
				item.functionName = functionName(body);
			} else if (!blockDecl) {
				item.decl = parseDecl(body);
			}

			items.add(item);
		}

		return items;
	}

	private static String functionName(List<Tok> body) {
		String prev = null;
		for (Tok t : body) {
			if (t.kind == Tok.Kind.SPACE) continue;
			if (t.is("(")) return prev;
			prev = t.kind == Tok.Kind.IDENT ? t.text : null;
		}
		return null;
	}

	/** Parses "[qualifiers] type declarator {, declarator};". Returns null when the statement has another shape. */
	public static Decl parseDecl(List<Tok> body) {
		List<Tok> t = new ArrayList<>(body.size());
		for (Tok x : body) {
			if (x.kind != Tok.Kind.SPACE && !x.text.isEmpty()) t.add(x);
		}

		Decl d = new Decl();
		int i = 0;
		int n = t.size();

		// qualifiers
		while (i < n) {
			Tok x = t.get(i);
			if (x.kind == Tok.Kind.IDENT && x.text.equals("layout") && i + 1 < n && t.get(i + 1).is("(")) {
				int depth = 0;
				StringBuilder sb = new StringBuilder();
				i++;
				while (i < n) {
					Tok y = t.get(i);
					if (y.is("(")) {
						depth++;
						if (depth > 1) sb.append(y.text);
					} else if (y.is(")")) {
						depth--;
						if (depth == 0) {
							i++;
							break;
						}
						sb.append(y.text);
					} else {
						sb.append(y.text).append(' ');
					}
					i++;
				}
				d.layout = d.layout == null ? sb.toString().trim() : d.layout + ", " + sb.toString().trim();
			} else if (x.kind == Tok.Kind.IDENT && QUALIFIERS.contains(x.text)) {
				d.qualifiers.add(x.text);
				i++;
			} else {
				break;
			}
		}

		if (i >= n || t.get(i).kind != Tok.Kind.IDENT) return null;
		d.type = t.get(i).text;
		i++;

		if (d.type.equals("struct")) return null;

		if (i < n && t.get(i).is("[")) {
			StringBuilder sb = new StringBuilder();
			i = readBracket(t, i, sb);
			d.typeArray = sb.toString();
		}

		// "layout(...) in;" style statements have no declarators
		if (i < n && t.get(i).is(";")) {
			return d.declarators.isEmpty() && d.type != null && QUALIFIERS.contains(d.type) ? null : d;
		}

		while (i < n) {
			Tok nameTok = t.get(i);
			if (nameTok.kind != Tok.Kind.IDENT) return null;
			Decl.Declarator dc = new Decl.Declarator();
			dc.name = nameTok.text;
			i++;

			if (i < n && t.get(i).is("[")) {
				StringBuilder sb = new StringBuilder();
				i = readBracket(t, i, sb);
				dc.arraySize = sb.toString();
			}

			if (i < n && t.get(i).is("(")) {
				// function prototype, not a variable declaration
				return null;
			}

			if (i < n && t.get(i).is("=")) {
				i++;
				int depth = 0;
				StringBuilder sb = new StringBuilder();
				while (i < n) {
					Tok y = t.get(i);
					if (y.is("(") || y.is("[") || y.is("{")) depth++;
					else if (y.is(")") || y.is("]") || y.is("}")) depth--;
					else if (depth == 0 && (y.is(",") || y.is(";"))) break;
					sb.append(y.text);
					if (y.kind == Tok.Kind.IDENT || y.kind == Tok.Kind.NUMBER) sb.append(' ');
					i++;
				}
				dc.init = sb.toString().trim();
			}

			d.declarators.add(dc);

			if (i < n && t.get(i).is(",")) {
				i++;
				continue;
			}

			break;
		}

		if (i >= n || !t.get(i).is(";")) return null;
		return d;
	}

	private static int readBracket(List<Tok> t, int i, StringBuilder sb) {
		int depth = 0;
		int n = t.size();
		while (i < n) {
			Tok y = t.get(i);
			if (y.is("[")) {
				depth++;
				if (depth > 1) sb.append(y.text);
			} else if (y.is("]")) {
				depth--;
				if (depth == 0) return i + 1;
				sb.append(y.text);
			} else {
				sb.append(y.text);
			}
			i++;
		}
		return i;
	}
}
