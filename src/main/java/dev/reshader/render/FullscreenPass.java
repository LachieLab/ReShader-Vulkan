package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;

/** One full-screen program of a pack (deferredN, compositeN or final), compiled and ready to draw. */
final class FullscreenPass implements AutoCloseable {
	final String name;
	/** colortex indices written, in attachment order. Empty for the final pass. */
	final int[] targets;
	final String[] samplers;
	final boolean usesFrameBlock;
	final boolean usesCustomBlock;
	final CompiledRenderPipeline pipeline;

	FullscreenPass(String name, int[] targets, String[] samplers, boolean usesFrameBlock, boolean usesCustomBlock, CompiledRenderPipeline pipeline) {
		this.name = name;
		this.targets = targets;
		this.samplers = samplers;
		this.usesFrameBlock = usesFrameBlock;
		this.usesCustomBlock = usesCustomBlock;
		this.pipeline = pipeline;
	}

	@Override
	public void close() {
		this.pipeline.close();
	}
}
