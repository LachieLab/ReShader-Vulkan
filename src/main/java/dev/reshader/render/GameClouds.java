package dev.reshader.render;

/**
 * Whether the game draws clouds. A pack that draws its own in their place has to know: the player may have switched
 * them off, a dimension may have none, and another mod may draw its own instead of the game's. All of that shows in
 * one thing, whether the game gets as far as drawing them, so that is what is watched. A pack hiding the game's
 * clouds changes nothing here: they are still drawn then, with a pipeline that leaves no mark.
 */
public final class GameClouds {
	private static boolean drawn;

	private GameClouds() {
	}

	/** The game is drawing its clouds. */
	public static void onDraw() {
		drawn = true;
	}

	/** Asked once at the start of each frame. */
	static boolean drawnLastFrame() {
		boolean result = drawn;
		drawn = false;
		return result;
	}
}
