package dev.reshader.mixin;

import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FeatureRenderDispatcher.class)
public class FeatureRenderDispatcherMixin {
	/**
	 * A dispatcher prepares one batch at a time, and the game's is still holding the level's when a shader pack
	 * has the hands drawn in the middle of the level. What is prepared meanwhile - the hands by the game, and
	 * whatever a mod draws along with them - is handed to a dispatcher kept for that.
	 */
	@Inject(method = "prepareFrame", at = @At("HEAD"), cancellable = true)
	private void reshader$prepareWithTheHands(SubmitNodeStorage storage, CallbackInfoReturnable<FeatureRenderDispatcher.PreparedFrame> cir) {
		FeatureRenderDispatcher hands = ShaderRenderer.earlyHandDispatcher();
		if (hands != null && hands != (Object) this) cir.setReturnValue(hands.prepareFrame(storage));
	}
}
