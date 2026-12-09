package dev.reshader.compat.sodium;

/** Access to the chunk renderer's record of which terrain layers have anything to draw. */
public interface ShadowDrawState {
	boolean[] reshader$shouldDraw();
}
