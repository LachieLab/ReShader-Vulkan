package dev.reshader.terrain;

/** Implemented by the game's mesh builder through a mixin. */
public interface TerrainBuilderExt {
	/** Makes the builder fill the extended terrain attributes; ignored for other vertex formats. */
	void reshader$setContext(TerrainContext context);
}
