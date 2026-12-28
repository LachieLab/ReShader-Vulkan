package dev.reshader.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Splits the main pass, so that a pack's deferred programs run between solid and see-through geometry.
 *
 * <p>Other mods add see-through things of their own at the end of the solid geometry (Better Clouds its clouds). Drawn
 * before the split they would be lit as solid blocks. The priority puts the split ahead of what such mods add in the
 * same place, and they are handed the pass that comes after it.
 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererSplitMixin {
	/** The pass opened by the split, until the game goes on to its see-through geometry. */
	@Unique
	private RenderPass reshader$translucentPass;

	@ModifyVariable(method = "executeSolid", at = @At("TAIL"), argsOnly = true)
	private RenderPass reshader$split(RenderPass renderPass) {
		RenderPass translucent = ShaderRenderer.beginTranslucent(renderPass);
		this.reshader$translucentPass = translucent == renderPass ? null : translucent;
		return translucent;
	}

	/** The game still holds the pass it opened itself, which the split has ended. */
	@ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
	private RenderPass reshader$continueAfterSplit(RenderPass renderPass) {
		RenderPass translucent = this.reshader$translucentPass;
		this.reshader$translucentPass = null;
		return translucent != null ? translucent : renderPass;
	}

	@Inject(method = "executeClassicTransparency", at = @At("RETURN"))
	private void reshader$endTranslucent(CallbackInfo ci, @Local(argsOnly = true) RenderPass renderPass) {
		ShaderRenderer.endTranslucent(renderPass);
	}
}
