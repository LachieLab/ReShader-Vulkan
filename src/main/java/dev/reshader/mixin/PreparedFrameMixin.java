package dev.reshader.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.reshader.render.ShadowCasters;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps shadow-only entities out of the passes the camera sees, see {@link ShadowCasters}. */
@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public abstract class PreparedFrameMixin {
	@Inject(
		method = "executePhase(Lnet/minecraft/client/renderer/feature/phase/FeatureRenderPhase;Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
		at = @At("HEAD"),
		cancellable = true
	)
	private void reshader$filterShadowCasters(FeatureRenderPhase<?> phase, FeatureFrameContext context, OitStage stage, RenderPass renderPass, CallbackInfo ci) {
		if (ShadowCasters.skips(phase)) ci.cancel();
	}
}
