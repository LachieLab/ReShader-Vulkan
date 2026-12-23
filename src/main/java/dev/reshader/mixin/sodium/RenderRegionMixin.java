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

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLongArray;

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

	/** The sections the shadow batches were built from, one bit each. */
	@Unique
	private final long[] reshader$shadowSections = new long[RenderRegion.REGION_SIZE + 63 >> 6];

	@Override
	public void reshader$setShadowSections(long[] sections) {
		if (Arrays.equals(sections, this.reshader$shadowSections)) return;
		System.arraycopy(sections, 0, this.reshader$shadowSections, 0, this.reshader$shadowSections.length);
		this.reshader$clearShadowBatches();
	}

	/** The sections no light from the sky falls on, one bit each. */
	@Unique
	private final AtomicLongArray reshader$sunless = new AtomicLongArray(RenderRegion.REGION_SIZE + 63 >> 6);

	@Override
	public void reshader$setSunless(int section, boolean sunless) {
		long bit = 1L << section;
		this.reshader$sunless.updateAndGet(section >> 6, sunless ? bits -> bits | bit : bits -> bits & ~bit);
	}

	@Override
	public boolean reshader$isSunless(int section) {
		return (this.reshader$sunless.get(section >> 6) & 1L << section) != 0L;
	}

	@Unique
	private void reshader$clearShadowBatches() {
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

	/** Whatever makes the region forget the camera's commands for a pass - a mesh that changed - holds for the shadow's as well. */
	@Inject(method = "clearCachedBatchFor", at = @At("HEAD"), cancellable = true)
	private void reshader$clearShadowBatch(TerrainRenderPass pass, CallbackInfo ci) {
		if (this.reshader$shadowBatches != null) {
			MultiDrawBatch batch = this.reshader$shadowBatches.get(pass);
			if (batch != null) batch.clear();
		}
		// Asked on behalf of the shadow pass, it is not about the camera's commands.
		if (SodiumShadowTerrain.active) ci.cancel();
	}

	@Inject(method = "clearAllCachedBatches", at = @At("HEAD"))
	private void reshader$clearAllShadowBatches(CallbackInfo ci) {
		this.reshader$clearShadowBatches();
	}

	@Inject(method = "delete", at = @At("HEAD"))
	private void reshader$deleteShadowBatches(CallbackInfo ci) {
		if (this.reshader$shadowBatches == null) return;
		for (MultiDrawBatch batch : this.reshader$shadowBatches.values()) batch.delete();
		this.reshader$shadowBatches = null;
	}
}
