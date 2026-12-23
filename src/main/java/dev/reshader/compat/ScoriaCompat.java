package dev.reshader.compat;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.reshader.ReShader;
import dev.reshader.render.ShaderRenderer;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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

	private final MethodHandle drawSeenThrough, reach;
	private final List<String> varyings;
	private final String vertexSource, fragmentSource;

	private ScoriaCompat(Class<?> api) throws Throwable {
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		this.drawSeenThrough = lookup.findStatic(api, "drawSeenThrough", MethodType.methodType(boolean.class, RenderPass.class));
		this.reach = lookup.findStatic(api, "reach", MethodType.methodType(float.class));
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

	/** Draws distant water into an open pass; false when there is none. */
	public static boolean drawSeenThrough(RenderPass pass) {
		if (INSTANCE == null) return false;
		try {
			return (boolean) INSTANCE.drawSeenThrough.invokeExact(pass);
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
