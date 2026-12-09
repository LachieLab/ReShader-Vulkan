package dev.reshader.render;

/** Attached to render passes that were redirected into the shader pack's render targets. */
public final class PassContext {
	public final Phase phase;
	public final WorldPipeline pipeline;
	/** Binding-table bits already applied to the pass. */
	long bound;
	/** What draws the enchantment glint over each draw of the pipeline now bound; null when it has none. */
	Variant overlay;

	public PassContext(Phase phase, WorldPipeline pipeline) {
		this.phase = phase;
		this.pipeline = pipeline;
	}

	/** Whether the pipeline now bound has its draws followed by one of the enchantment glint. */
	public boolean hasGlintOverlay() {
		return this.overlay != null;
	}
}
