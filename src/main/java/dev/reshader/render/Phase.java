package dev.reshader.render;

/** Coarse stage of world rendering; selects which pack program a draw is routed to. */
public enum Phase {
	SKY,
	SOLID,
	TRANSLUCENT,
	/** The hands and what they hold, drawn before the deferred programs run. */
	HAND,
	/** A hand that holds a see-through block, drawn after everything else. */
	HAND_TRANSLUCENT,
	/** Geometry drawn from the light's point of view into the shadow map. */
	SHADOW,
	/** Anything drawn into the world targets that is not one of the above (gizmos, overlays). */
	OTHER;

	public static final Phase[] VALUES = values();
}
