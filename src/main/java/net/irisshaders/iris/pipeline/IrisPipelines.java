package net.irisshaders.iris.pipeline;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.reshader.render.PipelineAssignments;

/**
 * Not part of the public API, but mods that derive their own pipelines from the game's commonly
 * call this to inherit the program assignment of the original; kept for them.
 */
public final class IrisPipelines {
	private IrisPipelines() {
	}

	public static void copyPipeline(RenderPipeline pipelineToCopy, RenderPipeline returnValue) {
		PipelineAssignments.copy(pipelineToCopy, returnValue);
	}
}
