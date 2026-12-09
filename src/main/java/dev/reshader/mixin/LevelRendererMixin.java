package dev.reshader.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
	/** Splits the main pass so deferred programs can run between opaque and translucent geometry. */
	@ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
	private RenderPass reshader$beginTranslucent(RenderPass renderPass) {
		return ShaderRenderer.beginTranslucent(renderPass);
	}

	@Inject(method = "executeClassicTransparency", at = @At("RETURN"))
	private void reshader$endTranslucent(CallbackInfo ci, @Local(argsOnly = true) RenderPass renderPass) {
		ShaderRenderer.endTranslucent(renderPass);
	}
}
