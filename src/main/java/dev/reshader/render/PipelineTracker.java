package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import dev.reshader.ReShader;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Tags every compiled pipeline with the description it was compiled from. */
public final class PipelineTracker {
	/** Several pipelines may go by one name: the game gives an item's pipeline and its enchanted twin the same. */
	private static final int PER_NAME = 8;
	/** The pipelines of each name, as each was last compiled. */
	private static final Map<String, Map<RenderPipeline, PipelineInfo>> LATEST = new ConcurrentHashMap<>();

	private PipelineTracker() {
	}

	/** The pipelines of that name as they were last compiled; none when no such pipeline has been yet. */
	static Collection<PipelineInfo> find(String location) {
		Map<RenderPipeline, PipelineInfo> infos = LATEST.get(location);
		return infos == null ? List.of() : infos.values();
	}

	private static void remember(RenderPipeline pipeline, PipelineInfo info) {
		Map<RenderPipeline, PipelineInfo> infos = LATEST.computeIfAbsent(pipeline.getLocation().toString(), name -> new ConcurrentHashMap<>());
		// Something that keeps making new pipelines under one name is not worth building ahead for.
		if (infos.size() >= PER_NAME && !infos.containsKey(pipeline)) infos.clear();
		infos.put(pipeline, info);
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
					remember(pipeline, info);
				}
				return compiled;
			};
		});
	}
}
