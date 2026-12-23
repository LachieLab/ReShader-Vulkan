package dev.reshader.terrain;

/**
 * Implemented by the game's chunk meshes, and by the mesher's results they are made from, through mixins.
 *
 * <p>A mesh is sunless when no light from the sky falls on any of it, as deep in a cave: whatever the sun
 * shines on lies in other meshes, and those cast the shadows. Packs that take shadows from places without sky
 * light anyway can have such meshes left out of the shadow map.
 */
public interface SunlessMesh {
	boolean reshader$sunless();

	void reshader$setSunless(boolean sunless);
}
