package dev.reshader.pack;

import java.util.Locale;

/**
 * What a pack says about one of its own textures in {@code shaders.properties}: an image file, or a
 * file of plain pixel data together with its layout -
 * {@code <path> <type> <internal format> <width> [<height> [<depth>]] <pixel format> <pixel type>}.
 */
public record TextureDirective(String path, boolean raw, int dimensions, String internalFormat, int width, int height, int depth,
							   String pixelFormat, String pixelType) {
	/** Parses the value of a texture property; null when it describes pixel data in a way that is not understood. */
	public static TextureDirective parse(String value) {
		String[] parts = value.trim().split("\\s+");
		if (parts.length == 0 || parts[0].isEmpty()) return null;
		String path = parts[0].startsWith("/") ? parts[0].substring(1) : parts[0];
		if (parts.length == 1) return new TextureDirective(path, false, 2, null, 0, 0, 0, null, null);

		int dimensions = switch (parts[1].toUpperCase(Locale.ROOT)) {
			case "TEXTURE_1D" -> 1;
			case "TEXTURE_2D", "TEXTURE_RECTANGLE" -> 2;
			case "TEXTURE_3D" -> 3;
			default -> 0;
		};
		if (dimensions == 0 || parts.length != 5 + dimensions) return null;

		int[] size = {1, 1, 1};
		try {
			for (int i = 0; i < dimensions; i++) {
				size[i] = Integer.parseInt(parts[3 + i]);
				if (size[i] < 1 || size[i] > 16384) return null;
			}
		} catch (NumberFormatException e) {
			return null;
		}

		return new TextureDirective(path, true, dimensions, parts[2].toUpperCase(Locale.ROOT), size[0], size[1], size[2],
			parts[3 + dimensions].toUpperCase(Locale.ROOT), parts[4 + dimensions].toUpperCase(Locale.ROOT));
	}

	/** The file a texture property names, whatever follows it. */
	public static String pathOf(String value) {
		String path = value.trim().split("\\s+")[0];
		return path.startsWith("/") ? path.substring(1) : path;
	}
}
