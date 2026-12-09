package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Program assignments other mods make for their own pipelines (through the Iris-compatible API).
 * An assignment takes precedence over what {@link ProgramMapping} would work out by itself.
 */
public final class PipelineAssignments {
	private static final Map<RenderPipeline, ProgramId> MAIN = new IdentityHashMap<>();
	private static final Map<RenderPipeline, ProgramId> SHADOW = new IdentityHashMap<>();
	private static volatile int revision;

	private PipelineAssignments() {
	}

	/** Changes whenever an assignment does; lets cached pipeline variants notice. */
	public static int revision() {
		return revision;
	}

	public static synchronized void assign(RenderPipeline pipeline, ProgramId program) {
		if (pipeline == null || program == null) return;
		if (MAIN.put(pipeline, program) != program) revision++;
	}

	public static synchronized void assignShadow(RenderPipeline pipeline, ProgramId program) {
		if (pipeline == null || program == null) return;
		if (SHADOW.put(pipeline, program) != program) revision++;
	}

	/** Gives {@code to} the assignments of {@code from}, for pipelines derived from another one. */
	public static synchronized void copy(RenderPipeline from, RenderPipeline to) {
		if (from == null || to == null) return;
		ProgramId main = MAIN.get(from);
		ProgramId shadow = SHADOW.get(from);
		if (main != null) assign(to, main);
		if (shadow != null) assignShadow(to, shadow);
	}

	public static synchronized ProgramId main(RenderPipeline pipeline) {
		return MAIN.isEmpty() ? null : MAIN.get(pipeline);
	}

	public static synchronized ProgramId shadow(RenderPipeline pipeline) {
		return SHADOW.isEmpty() ? null : SHADOW.get(pipeline);
	}
}
