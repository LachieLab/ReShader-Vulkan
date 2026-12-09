package dev.reshader.pack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shader packs put some directives in comments ({@code /* DRAWBUFFERS:0123 *}{@code /}, buffer
 * format constants, ...). Since they must still obey the surrounding {@code #if} blocks, they
 * are turned into harmless marker declarations before preprocessing and read back afterwards.
 */
public final class CommentDirectives {
	/** A {@code const type name = value;} line found inside a block comment. */
	public record CommentConst(String type, String name, String value) {
	}

	private static final Pattern DRAWBUFFERS = Pattern.compile("^\\s*DRAWBUFFERS\\s*:\\s*([0-9A-Fa-f]+)\\s*$");
	private static final Pattern RENDERTARGETS = Pattern.compile("^\\s*RENDERTARGETS\\s*:\\s*([0-9,\\s]+?)\\s*$");
	private static final Pattern CONST_LINE = Pattern.compile("^\\s*const\\s+(\\w+)\\s+(\\w+)\\s*=\\s*([^;]+?)\\s*;");
	private static final Pattern DB_MARKER = Pattern.compile("\\brs_db_([0-9A-Fa-f]+)\\b");
	private static final Pattern RT_MARKER = Pattern.compile("\\brs_rt_([0-9_]+)\\b");
	private static final Pattern DIR_MARKER = Pattern.compile("\\brs_dir_(\\d+)\\b");

	private CommentDirectives() {
	}

	/**
	 * Replaces directive comments with marker declarations.
	 *
	 * @param consts receives constants found in comments; the marker index is the list index
	 */
	public static String inline(String source, List<CommentConst> consts) {
		if (source.indexOf("/*") < 0) return source;

		StringBuilder out = new StringBuilder(source.length() + 128);
		int n = source.length();
		int i = 0;

		while (i < n) {
			char c = source.charAt(i);

			if (c == '/' && i + 1 < n && source.charAt(i + 1) == '/') {
				int end = source.indexOf('\n', i);
				if (end < 0) end = n;
				out.append(source, i, end);
				i = end;
				continue;
			}

			if (c == '/' && i + 1 < n && source.charAt(i + 1) == '*') {
				int end = source.indexOf("*/", i + 2);
				if (end < 0) {
					out.append(source, i, n);
					break;
				}

				String body = source.substring(i + 2, end);
				String replacement = convert(body, consts);

				if (replacement == null) {
					out.append(source, i, end + 2);
				} else {
					out.append(replacement);
					// keep the line count stable for error messages
					for (int k = 0; k < body.length(); k++) {
						if (body.charAt(k) == '\n') out.append('\n');
					}
				}

				i = end + 2;
				continue;
			}

			out.append(c);
			i++;
		}

		return out.toString();
	}

	private static String convert(String body, List<CommentConst> consts) {
		Matcher db = DRAWBUFFERS.matcher(body);
		if (db.matches()) return " const int rs_db_" + db.group(1) + " = 0; ";

		Matcher rt = RENDERTARGETS.matcher(body);
		if (rt.matches()) {
			String list = rt.group(1).replaceAll("\\s+", "").replace(',', '_');
			if (!list.isEmpty()) return " const int rs_rt_" + list + " = 0; ";
		}

		if (body.indexOf("const") < 0) return null;

		StringBuilder sb = null;
		for (String line : body.split("\n")) {
			Matcher m = CONST_LINE.matcher(line);
			if (m.find()) {
				if (sb == null) sb = new StringBuilder();
				sb.append(" const int rs_dir_").append(consts.size()).append(" = 0;");
				consts.add(new CommentConst(m.group(1), m.group(2), m.group(3)));
			}
		}

		return sb == null ? null : sb.toString();
	}

	/** Returns the draw buffers selected by the last directive in preprocessed source, or null. */
	public static int[] findDrawBuffers(String preprocessed) {
		int lastPos = -1;
		int[] result = null;

		Matcher db = DB_MARKER.matcher(preprocessed);
		while (db.find()) {
			if (db.start() > lastPos) {
				String digits = db.group(1);
				int[] buffers = new int[digits.length()];
				for (int i = 0; i < buffers.length; i++) buffers[i] = Character.digit(digits.charAt(i), 16);
				result = buffers;
				lastPos = db.start();
			}
		}

		Matcher rt = RT_MARKER.matcher(preprocessed);
		while (rt.find()) {
			if (rt.start() > lastPos) {
				String[] parts = rt.group(1).split("_");
				List<Integer> list = new ArrayList<>();
				for (String p : parts) {
					if (!p.isEmpty()) list.add(Integer.parseInt(p));
				}
				result = list.stream().mapToInt(Integer::intValue).toArray();
				lastPos = rt.start();
			}
		}

		return result;
	}

	/** Returns the comment constants whose markers survived preprocessing. */
	public static List<CommentConst> activeConsts(String preprocessed, List<CommentConst> consts) {
		List<CommentConst> active = new ArrayList<>();
		if (consts.isEmpty()) return active;
		Matcher m = DIR_MARKER.matcher(preprocessed);
		while (m.find()) {
			int index = Integer.parseInt(m.group(1));
			if (index < consts.size()) active.add(consts.get(index));
		}
		return active;
	}
}
