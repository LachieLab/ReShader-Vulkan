package dev.reshader.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import dev.reshader.render.PassContext;
import dev.reshader.render.PassExt;
import dev.reshader.render.ShaderRenderer;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import java.util.OptionalDouble;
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
	 * The game binds its block and entity textures with linear filtering and picks the nearest texel
	 * in its own shaders (the Texture Filtering option). Pack programs read them with plain
	 * {@code texture()}, as on OpenGL where the texture itself was nearest-filtered, so in a pack's
	 * pass the albedo texture gets a nearest-filtered sampler, mipmaps kept: otherwise close-up
	 * textures are smeared rather than pixelated.
	 */
	@ModifyVariable(
		method = "setUniform(Ljava/lang/String;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;)V",
		at = @At("HEAD"), argsOnly = true
	)
	private GpuSampler reshader$nearestAlbedo(GpuSampler sampler, @Local(argsOnly = true) String name) {
		if (this.reshader$context == null || sampler == null || !"Sampler0".equals(name) || sampler.getMagFilter() == FilterMode.NEAREST) return sampler;
		OptionalDouble maxLod = sampler.getMaxLod();
		boolean mipmaps = maxLod.isEmpty() || maxLod.getAsDouble() > 0.0;
		return RenderSystem.getSamplerCache().getSampler(sampler.getAddressModeU(), sampler.getAddressModeV(), FilterMode.NEAREST, FilterMode.NEAREST, mipmaps);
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
