package dev.reshader.compat.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;

/** Per-region state of the shadow pass, kept apart from what the camera's pass caches in the region. */
public interface ShadowRegion {
	/** The region's list of shadow-casting sections. */
	ChunkRenderList reshader$shadowList();

	/**
	 * Tells the region which of its sections the shadow pass about to be drawn has listed, one bit each. The draw
	 * commands built for the last shadow pass are kept if they were built from the same sections, and forgotten
	 * otherwise. (The region forgets them itself whenever a mesh of its changes.)
	 */
	void reshader$setShadowSections(long[] sections);

	/** Notes whether light from the sky falls on anything of a section's mesh; called by the threads that build meshes. */
	void reshader$setSunless(int section, boolean sunless);

	boolean reshader$isSunless(int section);
}
