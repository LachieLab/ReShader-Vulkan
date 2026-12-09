package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import dev.reshader.ReShader;

import java.util.concurrent.CompletableFuture;

/** Tags every compiled pipeline with the description it was compiled from. */
public final class PipelineTracker {
	private PipelineTracker() {
	}

	public static CompletableFuture<CompiledRenderPipeline.Pending> track(
		CompletableFuture<CompiledRenderPipeline.Pending> future, RenderPipeline pipeline, ShaderSource shaderSource
	) {
		// Pipelines ReShader builds itself are never substituted again.
		if (ReShader.MOD_ID.equals(pipeline.getLocation().getNamespace())) return future;

		return future.thenApply(pending -> {
			if (pending == null) return null;
			return () -> {
				CompiledRenderPipeline compiled = pending.finishCompile();
				if (compiled instanceof PipelineExt ext && ext.reshader$info() == null) {
					ext.reshader$setInfo(new PipelineInfo(pipeline, shaderSource));
				}
				return compiled;
			};
		});
	}
}
