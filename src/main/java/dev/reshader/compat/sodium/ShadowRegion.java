package dev.reshader.compat.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;

/** Per-region state of the shadow pass, kept apart from what the camera's pass caches in the region. */
public interface ShadowRegion {
	/** The region's list of shadow-casting sections. */
	ChunkRenderList reshader$shadowList();

	/** Forgets the draw commands built for the previous shadow pass. */
	void reshader$clearShadowBatches();
}
