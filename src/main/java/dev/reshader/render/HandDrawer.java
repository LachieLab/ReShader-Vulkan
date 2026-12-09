package dev.reshader.render;

/** Implemented (through a mixin) by the game renderer: draws the first-person hands on request. */
public interface HandDrawer {
	/** Draws the hands into the world's targets now, in the middle of the level, rather than after it. */
	void reshader$drawHands();
}
