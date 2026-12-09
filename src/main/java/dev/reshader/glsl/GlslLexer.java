package dev.reshader.glsl;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits GLSL text into tokens. Comments are dropped (replaced by a space); whitespace is
 * kept so the output stays readable and line numbers in compiler errors remain meaningful.
 */
public final class GlslLexer {
	private static final String[] PUNCT3 = {"<<=", ">>="};
	private static final String[] PUNCT2 = {"++", "--", "<<", ">>", "<=", ">=", "==", "!=", "&&", "||", "^^", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "##"};

	private GlslLexer() {
	}

	public static List<Tok> lex(String src) {
		List<Tok> out = new ArrayList<>(src.length() / 3);
		int n = src.length();
		int i = 0;
		boolean lineStart = true;

		while (i < n) {
			char c = src.charAt(i);

			if (c == '\n') {
				out.add(new Tok(Tok.Kind.SPACE, "\n"));
				i++;
				lineStart = true;
				continue;
			}

			if (c == ' ' || c == '\t' || c == '\r' || c == '\f') {
				int s = i;
				while (i < n && (src.charAt(i) == ' ' || src.charAt(i) == '\t' || src.charAt(i) == '\r' || src.charAt(i) == '\f')) i++;
				out.add(new Tok(Tok.Kind.SPACE, " "));
				continue;
			}

			if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
				while (i < n && src.charAt(i) != '\n') {
					// line continuation inside a comment
					if (src.charAt(i) == '\\' && i + 1 < n && src.charAt(i + 1) == '\n') i++;
					i++;
				}
				continue;
			}

			if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
				int end = src.indexOf("*/", i + 2);
				if (end < 0) end = n - 2;
				// keep newlines so line numbers stay stable
				for (int k = i; k < end + 2 && k < n; k++) {
					if (src.charAt(k) == '\n') out.add(new Tok(Tok.Kind.SPACE, "\n"));
				}
				out.add(new Tok(Tok.Kind.SPACE, " "));
				i = Math.min(n, end + 2);
				continue;
			}

			if (c == '#' && lineStart) {
				int s = i;
				while (i < n && src.charAt(i) != '\n') {
					if (src.charAt(i) == '\\' && i + 1 < n && src.charAt(i + 1) == '\n') i++;
					i++;
				}
				out.add(new Tok(Tok.Kind.DIRECTIVE, src.substring(s, i).stripTrailing()));
				lineStart = false;
				continue;
			}

			lineStart = false;

			if (Character.isLetter(c) || c == '_') {
				int s = i;
				while (i < n && (Character.isLetterOrDigit(src.charAt(i)) || src.charAt(i) == '_')) i++;
				out.add(new Tok(Tok.Kind.IDENT, src.substring(s, i)));
				continue;
			}

			if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(src.charAt(i + 1)))) {
				int s = i;
				while (i < n) {
					char d = src.charAt(i);
					if (Character.isLetterOrDigit(d) || d == '.') {
						i++;
					} else if ((d == '+' || d == '-') && i > s && (src.charAt(i - 1) == 'e' || src.charAt(i - 1) == 'E')
						&& !isHex(src, s)) {
						i++;
					} else {
						break;
					}
				}
				out.add(new Tok(Tok.Kind.NUMBER, src.substring(s, i)));
				continue;
			}

			String p = null;
			for (String cand : PUNCT3) {
				if (src.startsWith(cand, i)) { p = cand; break; }
			}
			if (p == null) {
				for (String cand : PUNCT2) {
					if (src.startsWith(cand, i)) { p = cand; break; }
				}
			}
			if (p == null) p = String.valueOf(c);
			out.add(new Tok(Tok.Kind.PUNCT, p));
			i += p.length();
		}

		return out;
	}

	private static boolean isHex(String src, int start) {
		return start + 1 < src.length() && src.charAt(start) == '0' && (src.charAt(start + 1) == 'x' || src.charAt(start + 1) == 'X');
	}

	public static String join(List<Tok> toks) {
		StringBuilder sb = new StringBuilder(toks.size() * 4);
		for (Tok t : toks) {
			if (t.kind == Tok.Kind.DIRECTIVE) {
				if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
				sb.append(t.text);
			} else {
				sb.append(t.text);
			}
		}
		return sb.toString();
	}
}
