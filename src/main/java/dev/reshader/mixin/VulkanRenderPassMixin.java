package dev.reshader.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game writes a pipeline's descriptors before every draw, and for a pipeline without any it writes none,
 * which Vulkan does not allow. None of the game's own pipelines is without, but the one ReShader draws
 * nothing with is.
 */
@Mixin(VulkanRenderPass.class)
public class VulkanRenderPassMixin {
	@Shadow
	protected VulkanRenderPipeline pipeline;

	@Shadow
	private boolean anyDescriptorDirty;

	@Inject(method = "pushDescriptors", at = @At("HEAD"), cancellable = true)
	private void reshader$skipEmptyDescriptors(CallbackInfo ci) {
		if (this.anyDescriptorDirty && this.pipeline != null && this.pipeline.uniforms().isEmpty()) {
			this.anyDescriptorDirty = false;
			ci.cancel();
		}
	}
}
