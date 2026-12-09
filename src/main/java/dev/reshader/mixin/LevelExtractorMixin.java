package dev.reshader.mixin;

import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@Shadow
	@Final
	private LevelRenderer levelRenderer;

	@Shadow
	public abstract void allChanged();

	/** A change of the chunk vertex format invalidates every mesh and the buffers holding them. */
	@Inject(method = "extract", at = @At("HEAD"))
	private void reshader$applyTerrainFormat(CallbackInfo ci) {
		if (TerrainFormat.applyRequest()) {
			this.levelRenderer.resetLevelRenderData();
			this.allChanged();
		}
	}
}
