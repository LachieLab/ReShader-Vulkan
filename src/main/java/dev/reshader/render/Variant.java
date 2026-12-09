package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;

/** A host pipeline rebuilt to draw into the pack's render targets. */
final class Variant {
	final CompiledRenderPipeline pipeline;
	/** Bits of {@link WorldPipeline}'s binding table this variant needs bound on the pass. */
	final long bindings;
	/** False for the shared do-nothing pipeline, which must not be closed with the variant. */
	final boolean owned;
	/** A second draw of the same geometry that lays the enchantment glint over the first; null as a rule. */
	Variant overlay;

	Variant(CompiledRenderPipeline pipeline, long bindings, boolean owned) {
		this.pipeline = pipeline;
		this.bindings = bindings;
		this.owned = owned;
	}
}
