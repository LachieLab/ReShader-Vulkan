package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import dev.reshader.render.ShaderRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(FrontendCommandEncoder.class)
public class FrontendCommandEncoderMixin {
	private static final String CREATE = "createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;";

	@ModifyVariable(method = CREATE, at = @At("HEAD"), argsOnly = true)
	private RenderPassDescriptor reshader$redirectPass(RenderPassDescriptor descriptor) {
		return ShaderRenderer.redirectPass(descriptor);
	}

	@ModifyReturnValue(method = CREATE, at = @At("RETURN"))
	private RenderPass reshader$passCreated(RenderPass pass) {
		ShaderRenderer.onPassCreated(pass);
		return pass;
	}
}
