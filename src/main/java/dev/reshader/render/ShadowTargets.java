package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * The textures of the shadow pass: depth with and without translucent geometry (shadowtex0 and
 * shadowtex1) and the colour targets shadow programs write (shadowcolorN).
 *
 * <p>Depth is stored the way packs expect to read it: zero at the near plane, one at the far
 * plane, unlike the game's own reversed depth buffers.
 */
final class ShadowTargets implements AutoCloseable {
	/** COPY_DST | COPY_SRC | TEXTURE_BINDING | RENDER_ATTACHMENT */
	private static final int USAGE = 15;

	final int resolution;
	final GpuTexture depth;
	final GpuTextureView depthView;
	final GpuTexture depthOpaque;
	final GpuTextureView depthOpaqueView;
	final GpuTexture[] color;
	final GpuTextureView[] colorView;

	ShadowTargets(ShadowSettings settings, int colorCount) {
		GpuDevice device = RenderSystem.getDevice();
		this.resolution = settings.resolution;
		this.depth = device.createTexture(() -> "ReShader shadowtex0", USAGE, GpuFormat.D32_FLOAT, this.resolution, this.resolution, 1, 1);
		this.depthView = device.createTextureView(this.depth);
		this.depthOpaque = device.createTexture(() -> "ReShader shadowtex1", USAGE, GpuFormat.D32_FLOAT, this.resolution, this.resolution, 1, 1);
		this.depthOpaqueView = device.createTextureView(this.depthOpaque);

		this.color = new GpuTexture[colorCount];
		this.colorView = new GpuTextureView[colorCount];
		for (int i = 0; i < colorCount; i++) {
			final int index = i;
			this.color[i] = device.createTexture(() -> "ReShader shadowcolor" + index, USAGE, settings.colorFormat[i], this.resolution, this.resolution, 1, 1);
			this.colorView[i] = device.createTextureView(this.color[i]);
		}
	}

	@Override
	public void close() {
		this.depthView.close();
		this.depth.close();
		this.depthOpaqueView.close();
		this.depthOpaque.close();
		for (int i = 0; i < this.color.length; i++) {
			this.colorView[i].close();
			this.color[i].close();
		}
	}
}
