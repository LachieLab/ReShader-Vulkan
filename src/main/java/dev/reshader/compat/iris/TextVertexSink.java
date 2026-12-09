package dev.reshader.compat.iris;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.irisshaders.iris.api.v0.IrisTextVertexSink;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.IntFunction;

/**
 * Text quads in the game's own world-text format; ReShader adapts pack programs to the vertex
 * format a pipeline already has, so no extended format is needed.
 */
final class TextVertexSink implements IrisTextVertexSink {
	private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR;

	private final ByteBuffer buffer;
	private int offset;

	TextVertexSink(int maxQuadCount, IntFunction<ByteBuffer> bufferProvider) {
		this.buffer = bufferProvider.apply(FORMAT.getVertexSize() * 4 * maxQuadCount).order(ByteOrder.nativeOrder());
	}

	@Override
	public VertexFormat getUnderlyingVertexFormat() {
		return FORMAT;
	}

	@Override
	public ByteBuffer getUnderlyingByteBuffer() {
		return this.buffer;
	}

	@Override
	public void quad(float x1, float y1, float x2, float y2, float z, int color, float u1, float v1, float u2, float v2, int light) {
		this.vertex(x1, y1, z, color, u1, v1, light);
		this.vertex(x1, y2, z, color, u1, v2, light);
		this.vertex(x2, y2, z, color, u2, v2, light);
		this.vertex(x2, y1, z, color, u2, v1, light);
	}

	private void vertex(float x, float y, float z, int color, float u, float v, int light) {
		// Absolute writes: the buffer's position and limit stay as the provider left them.
		ByteBuffer b = this.buffer;
		int o = this.offset;
		b.putFloat(o, x).putFloat(o + 4, y).putFloat(o + 8, z);
		b.putFloat(o + 12, u).putFloat(o + 16, v);
		b.putShort(o + 20, (short) (light & 0xFFFF)).putShort(o + 22, (short) (light >>> 16 & 0xFFFF));
		b.putInt(o + 24, color);
		this.offset = o + 28;
	}
}
