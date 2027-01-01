package dev.reshader.compat;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.reshader.ReShader;
import dev.reshader.render.ShaderRenderer;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Matrix4f;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Distant terrain drawn by Scoria, lit by the pack: reached through {@code dev.scoria.api.DistantTerrain}, by name, so
 * that ReShader neither needs Scoria nor holds any of its code. The shader code that unpacks its vertices comes from
 * Scoria itself. Without Scoria, or with one that has no such interface, distant terrain is left as it is.
 */
public final class ScoriaCompat {
	/** The version of the interface this was written for. */
	private static final int VERSION = 1;

	private static final ScoriaCompat INSTANCE = find();

	private final MethodHandle drawSeenThrough, reach, reachAround, prepareShadows, drawShadows, drawShadowsOfFluids;
	private MethodHandle mirror;
	private final List<String> varyings;
	private final String vertexSource, fragmentSource;

	private ScoriaCompat(Class<?> api) throws Throwable {
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		this.drawSeenThrough = lookup.findStatic(api, "drawSeenThrough", MethodType.methodType(boolean.class, RenderPass.class));
		this.reach = lookup.findStatic(api, "reach", MethodType.methodType(float.class));
		MethodHandle around = null;
		try {
			around = lookup.findStatic(api, "reach", MethodType.methodType(void.class, float[].class));
		} catch (NoSuchMethodException e) {
			ReShader.LOGGER.info("This Scoria only says how far its terrain goes at most: the fog at its end is the same all round");
		}
		this.reachAround = around;
		MethodHandle prepare = null, draw = null;
		try {
			prepare = lookup.findStatic(api, "prepareShadows", MethodType.methodType(boolean.class, Matrix4f.class, float.class));
			draw = lookup.findStatic(api, "drawShadows", MethodType.methodType(void.class, RenderPass.class));
		} catch (NoSuchMethodException e) {
			ReShader.LOGGER.info("This Scoria's distant terrain casts no shadows");
		}
		this.prepareShadows = prepare;
		this.drawShadows = draw;
		MethodHandle fluids = null;
		try {
			fluids = lookup.findStatic(api, "drawShadowsOfFluids", MethodType.methodType(boolean.class, RenderPass.class));
		} catch (NoSuchMethodException e) {
			ReShader.LOGGER.info("This Scoria's distant water does not colour the light that falls through it");
		}
		this.drawShadowsOfFluids = fluids;
		// A mirror image of distant terrain for the pack's water.
		try {
			java.util.function.DoubleSupplier height = ScoriaCompat::mirrorHeight;
			lookup.findStatic(api, "mirrorAt", MethodType.methodType(void.class, java.util.function.DoubleSupplier.class)).invokeExact(height);
			this.mirror = lookup.findStatic(api, "mirror", MethodType.methodType(com.mojang.renderpearl.api.textures.GpuTextureView.class));
		} catch (NoSuchMethodException e) {
			ReShader.LOGGER.info("This Scoria draws no mirror image of its distant terrain");
		}
		this.varyings = (List<String>) lookup.findStatic(api, "varyings", MethodType.methodType(List.class)).invokeExact();
		this.vertexSource = (String) lookup.findStatic(api, "vertexSource", MethodType.methodType(String.class)).invokeExact();
		this.fragmentSource = (String) lookup.findStatic(api, "fragmentSource", MethodType.methodType(String.class)).invokeExact();
		// Last: from here on Scoria leaves its water to ReShader.
		BooleanSupplier active = ShaderRenderer::isEnabled;
		lookup.findStatic(api, "drawnWithPack", MethodType.methodType(void.class, BooleanSupplier.class)).invokeExact(active);
	}

	private static ScoriaCompat find() {
		if (!FabricLoader.getInstance().isModLoaded("scoria") || Boolean.getBoolean("reshader.scoria.off")) return null;
		try {
			Class<?> api = Class.forName("dev.scoria.api.DistantTerrain");
			int version = api.getField("VERSION").getInt(null);
			if (version != VERSION) {
				ReShader.LOGGER.warn("Scoria's interface for shader packs has version {}, not {}: packs do not light distant terrain", version, VERSION);
				return null;
			}
			ScoriaCompat found = new ScoriaCompat(api);
			ReShader.LOGGER.info("Packs light the distant terrain of Scoria");
			return found;
		} catch (ClassNotFoundException e) {
			ReShader.LOGGER.warn("This Scoria is too old for shader packs to light its distant terrain");
		} catch (Throwable t) {
			ReShader.LOGGER.warn("Packs do not light the distant terrain of Scoria", t);
		}
		return null;
	}

	/** Whether distant terrain can be drawn with the pack. */
	public static boolean isActive() {
		return INSTANCE != null;
	}

	/** How far off distant terrain ends, in blocks; 0 without any. */
	public static float reach() {
		if (INSTANCE == null) return 0.0f;
		try {
			return (float) INSTANCE.reach.invokeExact();
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	/** How far off the terrain drawn ends in every direction, or {@code otherwise} without distant terrain. */
	public static void reachAround(float[] out, float otherwise) {
		Arrays.fill(out, 0.0f);
		if (INSTANCE != null) {
			if (INSTANCE.reachAround == null) Arrays.fill(out, reach());
			else {
				try {
					INSTANCE.reachAround.invokeExact(out);
				} catch (Throwable t) {
					throw new IllegalStateException(t);
				}
			}
		}
		for (int i = 0; i < out.length; i++) out[i] = Math.max(out[i], otherwise);
	}

	/** Draws distant water into an open pass; false when there is none. */
	public static boolean drawSeenThrough(RenderPass pass) {
		if (INSTANCE == null) return false;
		try {
			return (boolean) INSTANCE.drawSeenThrough.invokeExact(pass);
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	/** Gets ready to draw distant terrain into the shadow map, with no pass open; false when there is nothing to draw. */
	public static boolean prepareShadows(Matrix4f light, float distance) {
		if (INSTANCE == null || INSTANCE.drawShadows == null) return false;
		try {
			return (boolean) INSTANCE.prepareShadows.invokeExact(light, distance);
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	public static void drawShadows(RenderPass pass) {
		try {
			INSTANCE.drawShadows.invokeExact(pass);
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	/** Draws distant water into the shadow map, for the colour of the light below it, once {@link #prepareShadows} said yes; false when there is none. */
	public static boolean drawShadowsOfFluids(RenderPass pass) {
		if (INSTANCE.drawShadowsOfFluids == null) return false;
		try {
			return (boolean) INSTANCE.drawShadowsOfFluids.invokeExact(pass);
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	/** Frames counted, and the one in which a program last read the mirror image: by frames and not by the clock, which a slow frame would run out. */
	private static int mirrorFrames, mirrorAsked = -1000;

	/** The height in the world of the water that mirrors, or not a number while no program of the pack reads the mirror image. */
	private static double mirrorHeight() {
		if (!ShaderRenderer.isEnabled() || mirrorFrames - mirrorAsked > 3 || Boolean.getBoolean("reshader.mirror.off")) return Double.NaN;
		String given = System.getProperty("reshader.mirror.y");
		if (given != null) return Double.parseDouble(given);
		net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		// The surface of the sea: a ninth of a block below the top of its block.
		return level == null ? Double.NaN : level.getSeaLevel() - 1.0 / 9.0;
	}

	/** How far that water lies above a height (below: negative); far below without any. Asked once a frame. */
	public static float mirrorLevel(double from) {
		mirrorFrames++;
		double height = INSTANCE == null || INSTANCE.mirror == null ? Double.NaN : mirrorHeight();
		return Double.isNaN(height) ? -1.0e6f : (float) (height - from);
	}

	/** The mirror image of this frame, or null. Asking for it is what has it drawn. */
	public static com.mojang.renderpearl.api.textures.GpuTextureView mirror() {
		mirrorAsked = mirrorFrames;
		if (INSTANCE == null || INSTANCE.mirror == null) return null;
		try {
			return (com.mojang.renderpearl.api.textures.GpuTextureView) INSTANCE.mirror.invokeExact();
		} catch (Throwable t) {
			throw new IllegalStateException(t);
		}
	}

	/** {@code [flat ]<type> <name>} each. */
	public static List<String> varyings() {
		return INSTANCE.varyings;
	}

	public static String vertexSource() {
		return INSTANCE.vertexSource;
	}

	public static String fragmentSource() {
		return INSTANCE.fragmentSource;
	}
}
