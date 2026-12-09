package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import dev.reshader.render.PipelineTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Mixin(FrontendGpuDevice.class)
public class FrontendGpuDeviceMixin {
	@ModifyReturnValue(method = "compilePipeline", at = @At("RETURN"))
	private CompletableFuture<CompiledRenderPipeline.Pending> reshader$trackPipeline(
		CompletableFuture<CompiledRenderPipeline.Pending> original, RenderPipeline pipeline, ShaderSource shaderSource, Executor executor
	) {
		return PipelineTracker.track(original, pipeline, shaderSource);
	}
}
