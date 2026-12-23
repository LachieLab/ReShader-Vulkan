package dev.reshader.glsl;

import org.joml.Matrix4f;

/**
 * How the game's projections lay out depth, against the OpenGL convention packs are written for (near at -1, far at 1).
 *
 * <p>The game keeps depth reversed on every backend: 1 at the near plane, 0 at the far one. On Vulkan, and on OpenGL
 * with {@code GL_ARB_clip_control}, its projections make that range outright. On OpenGL without it they run from 1 to
 * -1, which the graphics card turns into the same 1 to 0 when it stores it. So only clip coordinates differ; depth read
 * from a texture or from {@code gl_FragCoord} is the same everywhere.
 */
public final class ClipSpace {
	private static volatile boolean zeroToOne = true;

	private ClipSpace() {
	}

	/** Set once the game's graphics device is known, before any program is translated. */
	public static void setZeroToOne(boolean value) {
		zeroToOne = value;
	}

	/** From the game's clip space to OpenGL's. */
	public static Matrix4f toGl() {
		return zeroToOne ? new Matrix4f().m22(-2.0f).m32(1.0f) : new Matrix4f().m22(-1.0f);
	}

	/** Squeezes the depth of a projection of the game's into the middle eighth of the range, 0.4375 to 0.5625 as stored. */
	public static Matrix4f handDepth() {
		return new Matrix4f().m22(0.125f).m32(zeroToOne ? 0.4375f : 0.0f);
	}

	/** {@link #toGl} as the value of a GLSL constant. */
	public static String toGlGlsl() {
		return zeroToOne
			? "mat4(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, -2.0, 0.0, 0.0, 0.0, 1.0, 1.0)"
			: "mat4(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0)";
	}

	/** The statement that takes {@code gl_Position} from OpenGL's clip space to the game's. */
	public static String fromGlGlsl() {
		return zeroToOne ? "gl_Position.z = (gl_Position.w - gl_Position.z) * 0.5;" : "gl_Position.z = -gl_Position.z;";
	}

	/**
	 * The statement that takes {@code gl_Position} from OpenGL's clip space to one that stores depth the conventional
	 * way round, 0 at the near plane, as shadow maps do. Empty where that is what OpenGL does by itself.
	 */
	public static String shadowFromGlGlsl() {
		return zeroToOne ? "gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;" : "";
	}
}
