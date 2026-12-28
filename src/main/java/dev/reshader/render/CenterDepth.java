package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;

/**
 * The depth in the middle of the screen, for packs that focus on what the player looks at. It is one pixel of
 * depthtex1, read back from the graphics card without waiting for it, so it is a frame or a few old.
 * On the render thread.
 */
final class CenterDepth implements AutoCloseable {
	private final GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "ReShader centre depth", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, Float.BYTES);
	private boolean onItsWay;
	private boolean closed;
	private float depth = Float.NaN;

	/** The last depth that arrived; not a number until one has. */
	float depth() {
		return this.depth;
	}

	/** Asks for the depth of this frame, unless an earlier one has not arrived yet. With no render pass open. */
	void read(GpuTexture depth) {
		if (this.onItsWay) return;
		this.onItsWay = true;
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(depth, this.buffer, 0L, this::arrived, 0, depth.getWidth(0) / 2, depth.getHeight(0) / 2, 1, 1);
	}

	private void arrived() {
		this.onItsWay = false;
		if (this.closed) {
			this.buffer.close();
			return;
		}
		try (GpuBufferSlice.MappedView view = this.buffer.map(true, false)) {
			this.depth = view.data().getFloat(0);
		}
	}

	@Override
	public void close() {
		this.closed = true;
		if (!this.onItsWay) this.buffer.close();
	}
}
