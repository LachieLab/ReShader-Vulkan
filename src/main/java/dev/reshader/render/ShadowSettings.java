package dev.reshader.render;

import com.mojang.renderpearl.api.GpuFormat;
import org.joml.Vector4f;

import java.util.Map;

/**
 * Shadow map configuration, read from the {@code const} directives of a pack's programs
 * ({@code shadowMapResolution}, {@code shadowDistance}, {@code shadowcolor0Format}, ...).
 */
public final class ShadowSettings {
	/** Number of shadow colour targets (shadowcolor0, shadowcolor1). */
	public static final int COLOR_COUNT = 2;

	/** Upper bound for the shadow map size; lets slow devices trade sharpness for speed. */
	private static final int MAX_RESOLUTION = Integer.getInteger("reshader.shadow.maxResolution", 8192);

	public final int resolution;
	/** Half the side length of the area the shadow map covers, in blocks. */
	public final float distance;
	/** When positive, geometry further than distance times this value from the camera is not drawn. */
	public final float renderDistanceMul;
	/** Entities further than distance times this value from the camera cast no shadow. */
	public final float entityDistanceMul;
	/** The shadow map only moves in steps of this many blocks, which keeps shadow edges from crawling. */
	public final float intervalSize;
	public final float nearPlane;
	public final float farPlane;
	/** Half the side length of the cube around the player a pack records blocks in while drawing the shadow map. */
	public final float voxelDistance;

	public final GpuFormat[] colorFormat = new GpuFormat[COLOR_COUNT];
	public final boolean[] colorClear = new boolean[COLOR_COUNT];
	public final Vector4f[] colorClearColor = new Vector4f[COLOR_COUNT];
	public final boolean[] colorNearest = new boolean[COLOR_COUNT];

	public ShadowSettings(Map<String, String> consts) {
		int requested = (int) number(consts, "shadowMapResolution", 1024.0f);
		this.resolution = Math.max(16, Math.min(MAX_RESOLUTION, requested));
		this.distance = Math.max(1.0f, number(consts, "shadowDistance", 160.0f));
		this.renderDistanceMul = number(consts, "shadowDistanceRenderMul", -1.0f);
		this.entityDistanceMul = Math.max(0.0f, number(consts, "entityShadowDistanceMul", 1.0f));
		this.intervalSize = number(consts, "shadowIntervalSize", 2.0f);
		this.nearPlane = number(consts, "shadowNearPlane", 0.05f);
		this.farPlane = number(consts, "shadowFarPlane", 256.0f);
		this.voxelDistance = Math.max(0.0f, number(consts, "voxelDistance", 0.0f));

		for (int i = 0; i < COLOR_COUNT; i++) {
			String format = consts.get("shadowcolor" + i + "Format");
			this.colorFormat[i] = format == null ? GpuFormat.RGBA8_UNORM : TargetSettings.parseFormat(format);

			String clear = consts.get("shadowcolor" + i + "Clear");
			this.colorClear[i] = clear == null || !clear.trim().equals("false");

			String color = consts.get("shadowcolor" + i + "ClearColor");
			Vector4f parsed = color == null ? null : TargetSettings.parseVec4(color);
			this.colorClearColor[i] = parsed != null ? parsed : new Vector4f(1.0f, 1.0f, 1.0f, 1.0f);

			String nearest = consts.get("shadowcolor" + i + "Nearest");
			this.colorNearest[i] = nearest != null && nearest.trim().equals("true");
		}
	}

	private static float number(Map<String, String> consts, String name, float fallback) {
		String text = consts.get(name);
		if (text == null) return fallback;
		try {
			return Float.parseFloat(text.trim().replaceAll("[fF]$", ""));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
