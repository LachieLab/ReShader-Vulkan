package dev.reshader.pack;

import dev.reshader.glsl.ShadercTool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One program of a pack (a vertex + fragment shader pair) with includes expanded and options
 * applied. Preprocessing is done lazily and yields the directives embedded in the source.
 */
public final class ProgramSource {
	private static final Pattern VERSION = Pattern.compile("(?m)^[ \\t]*#[ \\t]*version[ \\t]+(\\d+).*$");
	private static final Pattern EXTENSION = Pattern.compile("(?m)^[ \\t]*#[ \\t]*extension\\b.*$");
	private static final Pattern CODE_CONST = Pattern.compile("\\bconst\\s+(\\w+)\\s+(\\w+)\\s*=\\s*([^;]+?)\\s*;");

	public final String name;
	private final String vertexRaw;
	private final String fragmentRaw;
	private final Map<String, String> defines;

	private boolean preprocessed;
	private String vertex;
	private String fragment;
	private int[] drawBuffers;
	private final Map<String, String> constDirectives = new LinkedHashMap<>();

	public ProgramSource(String name, String vertexRaw, String fragmentRaw, Map<String, String> defines) {
		this.name = name;
		this.vertexRaw = vertexRaw;
		this.fragmentRaw = fragmentRaw;
		this.defines = defines;
	}

	private void ensurePreprocessed() {
		if (this.preprocessed) return;
		this.preprocessed = true;
		this.vertex = this.vertexRaw == null ? null : this.preprocessStage(this.vertexRaw, false);
		this.fragment = this.preprocessStage(this.fragmentRaw, true);
		this.drawBuffers = CommentDirectives.findDrawBuffers(this.fragment);
	}

	private String preprocessStage(String raw, boolean isFragment) {
		List<CommentDirectives.CommentConst> commentConsts = new ArrayList<>();
		String text = CommentDirectives.inline(raw, commentConsts);

		// The preprocessor only needs to accept the file; the real version is restored afterwards.
		int version = 110;
		Matcher vm = VERSION.matcher(text);
		if (vm.find()) {
			version = Integer.parseInt(vm.group(1));
			text = vm.replaceAll("");
		}
		text = EXTENSION.matcher(text).replaceAll("");
		text = "#version 450\n" + text;

		String out = ShadercTool.preprocess(this.name + (isFragment ? ".fsh" : ".vsh"), text, isFragment, this.defines);
		out = out.replaceFirst("#version 450[^\\n]*", "#version " + version);

		for (CommentDirectives.CommentConst c : CommentDirectives.activeConsts(out, commentConsts)) {
			this.constDirectives.put(c.name(), c.value());
		}

		Matcher cm = CODE_CONST.matcher(out);
		while (cm.find()) {
			String constName = cm.group(2);
			if (constName.startsWith("rs_")) continue;
			this.constDirectives.putIfAbsent(constName, cm.group(3));
		}

		return out;
	}

	/** Preprocessed vertex source, or null when the pack has no vertex shader for this program. */
	public String vertex() {
		this.ensurePreprocessed();
		return this.vertex;
	}

	public String fragment() {
		this.ensurePreprocessed();
		return this.fragment;
	}

	/** Draw buffers named by a DRAWBUFFERS/RENDERTARGETS directive, or null when absent. */
	public int[] drawBuffers() {
		this.ensurePreprocessed();
		return this.drawBuffers;
	}

	/** Every {@code const} declaration found in either stage (name to value text). */
	public Map<String, String> constDirectives() {
		this.ensurePreprocessed();
		return this.constDirectives;
	}
}
