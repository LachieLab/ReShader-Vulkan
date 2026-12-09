package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import dev.reshader.pack.PackDirectives;

/** One full-screen program of a pack (deferredN, compositeN or final), compiled and ready to draw. */
final class FullscreenPass implements AutoCloseable {
	final String name;
	/** colortex indices written, in attachment order. Empty for the final pass. */
	final int[] targets;
	final String[] samplers;
	/** colortex indices the program reads with mip levels; they are produced just before it runs. */
	final int[] mipTargets;
	final boolean usesFrameBlock;
	final boolean usesCustomBlock;
	final CompiledRenderPipeline pipeline;
	/**
	 * colortex indices whose two textures change places once the program has run: those it has drawn
	 * to, unless the pack says otherwise ({@code flip.<program>.<buffer>}).
	 */
	final int[] flipped;
	/** The part of its targets the program draws to ({@code scale.<program>}), or null for all of it. */
	final PackDirectives.Scale scale;

	FullscreenPass(
		String name, int[] targets, int[] flipped, PackDirectives.Scale scale, String[] samplers, int[] mipTargets, boolean usesFrameBlock,
		boolean usesCustomBlock, CompiledRenderPipeline pipeline
	) {
		this.name = name;
		this.targets = targets;
		this.flipped = flipped;
		this.scale = scale;
		this.samplers = samplers;
		this.mipTargets = mipTargets;
		this.usesFrameBlock = usesFrameBlock;
		this.usesCustomBlock = usesCustomBlock;
		this.pipeline = pipeline;
	}

	@Override
	public void close() {
		this.pipeline.close();
	}
}
