package dev.reshader.render;

import com.mojang.renderpearl.api.GpuFormat;
import dev.reshader.pack.PackDirectives;
import org.joml.Vector4f;

import java.util.Locale;
import java.util.Map;

/**
 * Per-pack render target configuration, read from the {@code const} directives embedded in
 * program sources ({@code colortex0Format}, {@code colortex3Clear}, ...).
 */
public final class TargetSettings {
	/** Number of colour targets a pack may address (colortex0 .. colortex15). */
	public static final int COUNT = 16;

	private static final String[] LEGACY = {"gcolor", "gdepth", "gnormal", "composite", "gaux1", "gaux2", "gaux3", "gaux4"};

	public final GpuFormat[] format = new GpuFormat[COUNT];
	public final boolean[] clear = new boolean[COUNT];
	public final Vector4f[] clearColor = new Vector4f[COUNT];
	public final boolean[] mipmap = new boolean[COUNT];
	/** Targets a pack gives a size of their own ({@code size.buffer.<name>}); null for the size of the view. */
	public final PackDirectives.BufferSize[] size = new PackDirectives.BufferSize[COUNT];

	public TargetSettings(Map<String, String> consts) {
		for (int i = 0; i < COUNT; i++) {
			String fmt = lookup(consts, i, "Format");
			this.format[i] = fmt == null ? GpuFormat.RGBA8_UNORM : parseFormat(fmt);

			String clr = lookup(consts, i, "Clear");
			this.clear[i] = clr == null || !clr.trim().equals("false");

			String color = lookup(consts, i, "ClearColor");
			this.clearColor[i] = color == null ? null : parseVec4(color);

			String mip = lookup(consts, i, "MipmapEnabled");
			this.mipmap[i] = mip != null && mip.trim().equals("true");
		}
	}

	/** The targets a program wants mip levels of ({@code const bool colortexNMipmapEnabled = true;}). */
	public static int[] mipmapped(Map<String, String> consts) {
		int[] found = new int[COUNT];
		int count = 0;
		for (int i = 0; i < COUNT; i++) {
			String mip = lookup(consts, i, "MipmapEnabled");
			if (mip != null && mip.trim().equals("true")) found[count++] = i;
		}
		return java.util.Arrays.copyOf(found, count);
	}

	/** Takes the sizes a pack gives its targets in {@code shaders.properties}. */
	public void applySizes(PackDirectives directives) {
		for (int i = 0; i < COUNT; i++) {
			PackDirectives.BufferSize size = directives.bufferSize("colortex" + i);
			if (size == null && i < LEGACY.length) size = directives.bufferSize(LEGACY[i]);
			// The size of the view, given as such, is no size of its own.
			if (size != null && size.relative() && size.width() == 1.0f && size.height() == 1.0f) size = null;
			this.size[i] = size;
		}
	}

	private static String lookup(Map<String, String> consts, int index, String suffix) {
		String v = consts.get("colortex" + index + suffix);
		if (v == null && index < LEGACY.length) v = consts.get(LEGACY[index] + suffix);
		return v;
	}

	/** Default clear colour: fog colour for colortex0 (filled in by the caller), white for colortex1. */
	public Vector4f clearColor(int index, Vector4f fogColor) {
		if (this.clearColor[index] != null) return this.clearColor[index];
		if (index == 0) return new Vector4f(fogColor.x, fogColor.y, fogColor.z, 1.0f);
		if (index == 1) return new Vector4f(1.0f, 1.0f, 1.0f, 1.0f);
		return new Vector4f(0.0f, 0.0f, 0.0f, 0.0f);
	}

	static Vector4f parseVec4(String text) {
		int open = text.indexOf('(');
		int close = text.lastIndexOf(')');
		if (open < 0 || close < open) return null;
		String[] parts = text.substring(open + 1, close).split(",");
		float[] v = {0.0f, 0.0f, 0.0f, 0.0f};
		try {
			for (int i = 0; i < Math.min(4, parts.length); i++) {
				v[i] = Float.parseFloat(parts[i].trim().replaceAll("[fF]$", ""));
			}
			if (parts.length == 1) v[1] = v[2] = v[3] = v[0];
		} catch (NumberFormatException e) {
			return null;
		}
		return new Vector4f(v[0], v[1], v[2], v[3]);
	}

	/**
	 * Maps an OpenGL internal format name to the closest format that can be rendered to.
	 * Three-channel formats are widened to four channels, which is what drivers do anyway.
	 */
	public static GpuFormat parseFormat(String name) {
		return switch (name.trim().toUpperCase(Locale.ROOT)) {
			case "R8" -> GpuFormat.R8_UNORM;
			case "RG8" -> GpuFormat.RG8_UNORM;
			case "RGB8", "RGBA8", "RGB5", "RGB5_A1", "RGBA4", "RGB565", "RGBA2", "R3_G3_B2", "RGB", "RGBA" -> GpuFormat.RGBA8_UNORM;
			case "R8_SNORM" -> GpuFormat.R8_SNORM;
			case "RG8_SNORM" -> GpuFormat.RG8_SNORM;
			case "RGB8_SNORM", "RGBA8_SNORM" -> GpuFormat.RGBA8_SNORM;
			case "R16" -> GpuFormat.R16_UNORM;
			case "RG16" -> GpuFormat.RG16_UNORM;
			case "RGB16", "RGBA16", "RGB12", "RGBA12" -> GpuFormat.RGBA16_UNORM;
			case "R16_SNORM" -> GpuFormat.R16_SNORM;
			case "RG16_SNORM" -> GpuFormat.RG16_SNORM;
			case "RGB16_SNORM", "RGBA16_SNORM" -> GpuFormat.RGBA16_SNORM;
			case "R16F" -> GpuFormat.R16_FLOAT;
			case "RG16F" -> GpuFormat.RG16_FLOAT;
			case "RGB16F", "RGBA16F", "RGB9_E5" -> GpuFormat.RGBA16_FLOAT;
			case "R32F" -> GpuFormat.R32_FLOAT;
			case "RG32F" -> GpuFormat.RG32_FLOAT;
			case "RGB32F", "RGBA32F" -> GpuFormat.RGBA32_FLOAT;
			case "R11F_G11F_B10F" -> GpuFormat.RG11B10_FLOAT;
			case "RGB10_A2", "RGB10" -> GpuFormat.RGB10A2_UNORM;
			case "R8I" -> GpuFormat.R8_SINT;
			case "RG8I" -> GpuFormat.RG8_SINT;
			case "RGB8I", "RGBA8I" -> GpuFormat.RGBA8_SINT;
			case "R8UI" -> GpuFormat.R8_UINT;
			case "RG8UI" -> GpuFormat.RG8_UINT;
			case "RGB8UI", "RGBA8UI" -> GpuFormat.RGBA8_UINT;
			case "R16I" -> GpuFormat.R16_SINT;
			case "RG16I" -> GpuFormat.RG16_SINT;
			case "RGB16I", "RGBA16I" -> GpuFormat.RGBA16_SINT;
			case "R16UI" -> GpuFormat.R16_UINT;
			case "RG16UI" -> GpuFormat.RG16_UINT;
			case "RGB16UI", "RGBA16UI" -> GpuFormat.RGBA16_UINT;
			case "R32I" -> GpuFormat.R32_SINT;
			case "RG32I" -> GpuFormat.RG32_SINT;
			case "RGB32I", "RGBA32I" -> GpuFormat.RGBA32_SINT;
			case "R32UI" -> GpuFormat.R32_UINT;
			case "RG32UI" -> GpuFormat.RG32_UINT;
			case "RGB32UI", "RGBA32UI" -> GpuFormat.RGBA32_UINT;
			default -> GpuFormat.RGBA8_UNORM;
		};
	}

	public static boolean isInteger(GpuFormat format) {
		return switch (format.componentType()) {
			case UINT_8, UINT_16, UINT_32, SINT_8, SINT_16, SINT_32 -> true;
			default -> format == GpuFormat.RGB10A2_UINT;
		};
	}
}
