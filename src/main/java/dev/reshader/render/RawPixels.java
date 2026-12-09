package dev.reshader.render;

import dev.reshader.pack.TextureDirective;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Plain pixel data of a pack, as OpenGL would take it, turned into what a texture here can hold.
 * <p>
 * Formats of three channels are widened to four, since graphics cards rarely take them, and a texture
 * of three dimensions - which the game's renderer does not have - is laid out as an atlas of its
 * slices, each with a border of one texel that repeats or extends the slice, so that filtered reads
 * along its edges come out right.
 */
public final class RawPixels {
	/** How a channel is stored. */
	public enum Kind {
		UNORM8(1), SNORM8(1), UNORM16(2), SNORM16(2), FLOAT16(2), FLOAT32(4);

		final int bytes;

		Kind(int bytes) {
			this.bytes = bytes;
		}
	}

	/** The channels of a pixel as they are in the file. */
	private enum Source {
		U8(1), S8(1), U16(2), S16(2), U32(4), S32(4), F16(2), F32(4);

		final int bytes;

		Source(int bytes) {
			this.bytes = bytes;
		}
	}

	/** Pixels ready for a texture: {@code channels} is 1, 2 or 4. */
	public record Image(Kind kind, int channels, int width, int height, ByteBuffer pixels) {
		public int bytesPerPixel() {
			return this.kind.bytes * this.channels;
		}
	}

	private RawPixels() {
	}

	/** Slices per row of the atlas a texture of that depth is laid out as. */
	public static int columns(int depth) {
		int columns = 1;
		while (columns * columns < depth) columns++;
		return columns;
	}

	/**
	 * Decodes the pixel data a directive describes. The result holds the texture's rows one after the
	 * other, slice by slice. Throws {@link IllegalArgumentException} when the description is not understood or
	 * does not fit the data.
	 */
	public static Image decode(TextureDirective directive, byte[] data) {
		int[] order = switch (directive.pixelFormat()) {
			case "RED", "R", "LUMINANCE", "ALPHA" -> new int[]{0};
			case "RG", "LUMINANCE_ALPHA" -> new int[]{0, 1};
			case "RGB" -> new int[]{0, 1, 2};
			case "BGR" -> new int[]{2, 1, 0};
			case "RGBA" -> new int[]{0, 1, 2, 3};
			case "BGRA" -> new int[]{2, 1, 0, 3};
			default -> throw new IllegalArgumentException("pixel format " + directive.pixelFormat() + " is not supported");
		};
		Source source = switch (directive.pixelType()) {
			case "UNSIGNED_BYTE" -> Source.U8;
			case "BYTE" -> Source.S8;
			case "UNSIGNED_SHORT" -> Source.U16;
			case "SHORT" -> Source.S16;
			case "UNSIGNED_INT" -> Source.U32;
			case "INT" -> Source.S32;
			case "HALF_FLOAT" -> Source.F16;
			case "FLOAT" -> Source.F32;
			default -> throw new IllegalArgumentException("pixel type " + directive.pixelType() + " is not supported");
		};

		String format = directive.internalFormat();
		int formatChannels = formatChannels(format);
		Kind kind = formatKind(format);
		int channels = formatChannels == 3 ? 4 : formatChannels;

		long count = (long) directive.width() * directive.height() * directive.depth();
		long needed = count * order.length * source.bytes;
		if (needed > data.length) {
			throw new IllegalArgumentException("the file holds " + data.length + " bytes where its description needs " + needed);
		}
		if (count * channels * kind.bytes > Integer.MAX_VALUE) throw new IllegalArgumentException("the texture is too large");

		ByteBuffer in = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
		ByteBuffer out = ByteBuffer.allocate((int) (count * channels * kind.bytes)).order(ByteOrder.LITTLE_ENDIAN);
		boolean sameBits = sameBits(source, kind);
		float[] pixel = new float[4];
		long[] bits = new long[4];
		int position = 0;

		for (long p = 0; p < count; p++) {
			pixel[0] = pixel[1] = pixel[2] = 0.0f;
			pixel[3] = 1.0f;
			bits[0] = bits[1] = bits[2] = 0L;
			bits[3] = -1L;
			for (int channel : order) {
				switch (source) {
					case U8 -> {
						int v = in.get(position) & 0xFF;
						bits[channel] = v;
						pixel[channel] = v / 255.0f;
					}
					case S8 -> {
						int v = in.get(position);
						bits[channel] = v;
						pixel[channel] = Math.max(v / 127.0f, -1.0f);
					}
					case U16 -> {
						int v = in.getShort(position) & 0xFFFF;
						bits[channel] = v;
						pixel[channel] = v / 65535.0f;
					}
					case S16 -> {
						int v = in.getShort(position);
						bits[channel] = v;
						pixel[channel] = Math.max(v / 32767.0f, -1.0f);
					}
					case U32 -> pixel[channel] = (float) ((in.getInt(position) & 0xFFFFFFFFL) / 4294967295.0);
					case S32 -> pixel[channel] = (float) Math.max(in.getInt(position) / 2147483647.0, -1.0);
					case F16 -> {
						short v = in.getShort(position);
						bits[channel] = v;
						pixel[channel] = Float.float16ToFloat(v);
					}
					case F32 -> pixel[channel] = in.getFloat(position);
				}
				position += source.bytes;
			}

			for (int c = 0; c < channels; c++) {
				if (sameBits && hasChannel(order, c)) {
					if (kind.bytes == 1) out.put((byte) bits[c]);
					else out.putShort((short) bits[c]);
					continue;
				}
				float v = pixel[c];
				switch (kind) {
					case UNORM8 -> out.put((byte) Math.round(Math.clamp(v, 0.0f, 1.0f) * 255.0f));
					case SNORM8 -> out.put((byte) Math.round(Math.clamp(v, -1.0f, 1.0f) * 127.0f));
					case UNORM16 -> out.putShort((short) Math.round(Math.clamp(v, 0.0f, 1.0f) * 65535.0f));
					case SNORM16 -> out.putShort((short) Math.round(Math.clamp(v, -1.0f, 1.0f) * 32767.0f));
					case FLOAT16 -> out.putShort(Float.floatToFloat16(v));
					case FLOAT32 -> out.putFloat(v);
				}
			}
		}

		out.flip();
		return new Image(kind, channels, directive.width(), directive.height() * directive.depth(), out);
	}

	private static boolean hasChannel(int[] order, int channel) {
		for (int c : order) {
			if (c == channel) return true;
		}
		return false;
	}

	/** Whether a channel of the file can be stored as it is. */
	private static boolean sameBits(Source source, Kind kind) {
		return switch (kind) {
			case UNORM8 -> source == Source.U8;
			case SNORM8 -> source == Source.S8;
			case UNORM16 -> source == Source.U16;
			case SNORM16 -> source == Source.S16;
			case FLOAT16 -> source == Source.F16;
			case FLOAT32 -> false;
		};
	}

	private static int formatChannels(String format) {
		if (format.startsWith("RGBA")) return 4;
		if (format.startsWith("RGB") || format.startsWith("R11F") || format.startsWith("R3_")) return format.contains("_A") ? 4 : 3;
		if (format.startsWith("RG")) return 2;
		if (format.startsWith("R")) return 1;
		throw new IllegalArgumentException("texture format " + format + " is not supported");
	}

	private static Kind formatKind(String format) {
		if (format.endsWith("UI") || format.endsWith("I")) throw new IllegalArgumentException("integer texture format " + format + " is not supported");
		if (format.contains("32F")) return Kind.FLOAT32;
		if (format.endsWith("F") || format.equals("RGB9_E5")) return Kind.FLOAT16;
		boolean signed = format.endsWith("_SNORM");
		String digits = format.replaceAll("[^0-9]", " ").trim();
		int bits = digits.isEmpty() ? 8 : Integer.parseInt(digits.split("\\s+")[0]);
		if (bits > 8) return signed ? Kind.SNORM16 : Kind.UNORM16;
		return signed ? Kind.SNORM8 : Kind.UNORM8;
	}

	/**
	 * Lays the slices of a texture of three dimensions out as an atlas: {@code columns} slices per row,
	 * each with a border of one texel all around that repeats the slice or extends its edge.
	 */
	public static Image atlas(Image volume, int width, int height, int depth, boolean clamp) {
		int columns = columns(depth);
		int rows = (depth + columns - 1) / columns;
		int bpp = volume.bytesPerPixel();
		int tileWidth = width + 2;
		int tileHeight = height + 2;
		int atlasWidth = columns * tileWidth;
		int atlasHeight = rows * tileHeight;

		ByteBuffer in = volume.pixels();
		ByteBuffer out = ByteBuffer.allocate(atlasWidth * atlasHeight * bpp).order(ByteOrder.LITTLE_ENDIAN);
		byte[] row = new byte[width * bpp];

		for (int z = 0; z < depth; z++) {
			int tileX = z % columns * tileWidth;
			int tileY = z / columns * tileHeight;
			for (int ty = -1; ty <= height; ty++) {
				int y = clamp ? Math.clamp(ty, 0, height - 1) : Math.floorMod(ty, height);
				in.get((z * height + y) * width * bpp, row);
				int at = ((tileY + ty + 1) * atlasWidth + tileX) * bpp;
				// the border texel on the left, the slice's row, the border texel on the right
				out.put(at, row, clamp ? 0 : (width - 1) * bpp, bpp);
				out.put(at + bpp, row);
				out.put(at + (width + 1) * bpp, row, clamp ? (width - 1) * bpp : 0, bpp);
			}
		}

		return new Image(volume.kind(), volume.channels(), atlasWidth, atlasHeight, out);
	}
}
