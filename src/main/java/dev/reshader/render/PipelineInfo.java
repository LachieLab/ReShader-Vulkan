package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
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
	/** Variants started ahead of their first use, indexed like {@link #variants}; null when there are none. */
	WorldPipeline.VariantTask[] pending;

	/** Programs another mod assigned to this pipeline, as of {@link #assignments}. */
	ProgramId assignedMain, assignedShadow;
	int assignments = -1;

	/** The same pipeline for chunk meshes in the extended terrain format, once needed. */
	CompiledRenderPipeline extended;
	/** Whether the pipeline draws chunk meshes: 0 unknown, 1 yes, 2 no. */
	byte chunks;

	public PipelineInfo(RenderPipeline source, ShaderSource shaderSource) {
		this.source = source;
		this.shaderSource = shaderSource;
	}
}
