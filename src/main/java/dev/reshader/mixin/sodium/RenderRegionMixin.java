package dev.reshader.mixin.sodium;

import dev.reshader.compat.sodium.ShadowRegion;
import dev.reshader.compat.sodium.SodiumShadowTerrain;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.caffeinemc.mods.sodium.client.gpu.device.batch.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * A region caches the draw commands of the sections the camera sees. The shadow pass draws a
 * different set of sections, so it gets command batches of its own.
 */
@Mixin(RenderRegion.class)
public class RenderRegionMixin implements ShadowRegion {
	@Unique
	private Map<TerrainRenderPass, MultiDrawBatch> reshader$shadowBatches;

	@Unique
	private ChunkRenderList reshader$shadowList;

	@Override
	public ChunkRenderList reshader$shadowList() {
		if (this.reshader$shadowList == null) this.reshader$shadowList = new ChunkRenderList((RenderRegion) (Object) this);
		return this.reshader$shadowList;
	}

	@Override
	public void reshader$clearShadowBatches() {
		if (this.reshader$shadowBatches == null) return;
		for (MultiDrawBatch batch : this.reshader$shadowBatches.values()) batch.clear();
	}

	@Inject(method = "getCachedBatch", at = @At("HEAD"), cancellable = true)
	private void reshader$shadowBatch(TerrainRenderPass pass, CallbackInfoReturnable<MultiDrawBatch> cir) {
		if (!SodiumShadowTerrain.active) return;
		if (this.reshader$shadowBatches == null) this.reshader$shadowBatches = new Reference2ReferenceOpenHashMap<>();
		MultiDrawBatch batch = this.reshader$shadowBatches.get(pass);
		if (batch == null) {
			batch = MultiDrawBatch.newBatch(ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE + 1);
			this.reshader$shadowBatches.put(pass, batch);
		}
		cir.setReturnValue(batch);
	}

	@Inject(method = "clearCachedBatchFor", at = @At("HEAD"), cancellable = true)
	private void reshader$clearShadowBatch(TerrainRenderPass pass, CallbackInfo ci) {
		if (!SodiumShadowTerrain.active) return;
		ci.cancel();
		if (this.reshader$shadowBatches == null) return;
		MultiDrawBatch batch = this.reshader$shadowBatches.get(pass);
		if (batch != null) batch.clear();
	}

	@Inject(method = "delete", at = @At("HEAD"))
	private void reshader$deleteShadowBatches(CallbackInfo ci) {
		if (this.reshader$shadowBatches == null) return;
		for (MultiDrawBatch batch : this.reshader$shadowBatches.values()) batch.delete();
		this.reshader$shadowBatches = null;
	}
}
