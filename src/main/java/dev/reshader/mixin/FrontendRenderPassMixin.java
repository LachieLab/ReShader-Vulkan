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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

	/** The pipeline the pass was last given, after any swap. */
	@Unique
	private CompiledRenderPipeline reshader$bound;
	/** Set while a draw is repeated for the enchantment glint. */
	@Unique
	private boolean reshader$repeating;

	@ModifyVariable(method = "setPipeline", at = @At("HEAD"), argsOnly = true)
	private CompiledRenderPipeline reshader$swapPipeline(CompiledRenderPipeline pipeline) {
		if (this.reshader$repeating) return pipeline;
		PassContext context = this.reshader$context;
		CompiledRenderPipeline swapped = context == null ? ShaderRenderer.swapUnmanaged(pipeline) : ShaderRenderer.swapPipeline(context, (RenderPass) (Object) this, pipeline);
		this.reshader$bound = swapped;
		return swapped;
	}

	/**
	 * The game draws an enchanted item or piece of armour once, glint included. A shader pack draws the glint with
	 * a program of its own, so the draw is repeated with that.
	 */
	@Inject(method = "drawIndexed", at = @At("TAIL"))
	private void reshader$drawGlint(int indexCount, int instanceCount, int firstIndex, int vertexOffset, int firstInstance, CallbackInfo ci) {
		PassContext context = this.reshader$context;
		if (context == null || !context.hasGlintOverlay() || this.reshader$repeating) return;
		RenderPass pass = (RenderPass) (Object) this;
		CompiledRenderPipeline overlay = ShaderRenderer.glintOverlay(context, pass);
		CompiledRenderPipeline bound = this.reshader$bound;
		if (overlay == null || bound == null) return;

		this.reshader$repeating = true;
		try {
			pass.setPipeline(overlay);
			pass.drawIndexed(indexCount, instanceCount, firstIndex, vertexOffset, firstInstance);
			pass.setPipeline(bound);
		} finally {
			this.reshader$repeating = false;
		}
	}
}
