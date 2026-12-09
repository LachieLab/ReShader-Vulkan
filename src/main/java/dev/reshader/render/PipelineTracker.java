package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import dev.reshader.ReShader;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Tags every compiled pipeline with the description it was compiled from. */
public final class PipelineTracker {
	/** The most recently compiled pipeline of each name. */
	private static final Map<String, PipelineInfo> LATEST = new ConcurrentHashMap<>();

	private PipelineTracker() {
	}

	/** The pipeline of that name as it was last compiled, or null when none has been yet. */
	static PipelineInfo find(String location) {
		return LATEST.get(location);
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
					PipelineInfo info = new PipelineInfo(pipeline, shaderSource);
					ext.reshader$setInfo(info);
					LATEST.put(pipeline.getLocation().toString(), info);
				}
				return compiled;
			};
		});
	}
}
