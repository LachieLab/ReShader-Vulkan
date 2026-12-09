package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;

/**
 * What a compiled pipeline was built from. Recorded for every pipeline the game or another mod
 * compiles so that an equivalent pipeline running a shader pack program can be derived later.
 */
public final class PipelineInfo {
	public final RenderPipeline source;
	public final ShaderSource shaderSource;

	/** Variants of this pipeline, indexed by {@link Phase}; valid for {@link #generation} only. */
	Variant[] variants;
	int generation = -1;

	public PipelineInfo(RenderPipeline source, ShaderSource shaderSource) {
		this.source = source;
		this.shaderSource = shaderSource;
	}
}
