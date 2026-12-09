package dev.reshader.render;

/** Attached to render passes that were redirected into the shader pack's render targets. */
public final class PassContext {
	public final Phase phase;
	public final WorldPipeline pipeline;
	/** Binding-table bits already applied to the pass. */
	long bound;

	public PassContext(Phase phase, WorldPipeline pipeline) {
		this.phase = phase;
		this.pipeline = pipeline;
	}
}
