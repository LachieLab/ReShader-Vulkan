package dev.reshader.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import dev.reshader.render.PassContext;
import dev.reshader.render.PassExt;
import dev.reshader.render.ShaderRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(FrontendRenderPass.class)
public class FrontendRenderPassMixin implements PassExt {
	@Unique
	private PassContext reshader$context;

	@Override
	public PassContext reshader$context() {
		return this.reshader$context;
	}

	@Override
	public void reshader$setContext(PassContext context) {
		this.reshader$context = context;
	}

	@ModifyVariable(method = "setPipeline", at = @At("HEAD"), argsOnly = true)
	private CompiledRenderPipeline reshader$swapPipeline(CompiledRenderPipeline pipeline) {
		PassContext context = this.reshader$context;
		return context == null ? ShaderRenderer.swapUnmanaged(pipeline) : ShaderRenderer.swapPipeline(context, (RenderPass) (Object) this, pipeline);
	}
}
