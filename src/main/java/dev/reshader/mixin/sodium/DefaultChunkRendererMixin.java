package dev.reshader.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.reshader.compat.sodium.ShadowDrawState;
import dev.reshader.compat.sodium.SodiumShadowTerrain;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DefaultChunkRenderer.class)
public class DefaultChunkRendererMixin implements ShadowDrawState {
	@Shadow
	@Final
	private boolean[] shouldDraw;

	@Override
	public boolean[] reshader$shouldDraw() {
		return this.shouldDraw;
	}

	/** Which faces the camera can see says nothing about which ones the light reaches. */
	@ModifyExpressionValue(
		method = "prepare",
		at = @At(value = "FIELD", target = "Lnet/caffeinemc/mods/sodium/client/gui/SodiumOptions$PerformanceSettings;useBlockFaceCulling:Z")
	)
	private boolean reshader$allFacesCastShadows(boolean original) {
		return original && !SodiumShadowTerrain.active;
	}
}
