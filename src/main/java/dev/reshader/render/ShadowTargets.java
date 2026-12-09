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
	/** The colour targets, by attachment slot. */
	final GpuTexture[] color;
	final GpuTextureView[] colorView;
	/**
	 * A second texture for each colour target that programs draw to while reading the shadow map
	 * (shadowcomp); null for the others. It changes places with the first after such a program.
	 */
	final GpuTexture[] alternate;
	final GpuTextureView[] alternateView;

	/**
	 * @param colorTargets the shadowcolor index of each attachment slot
	 * @param alternates   the shadowcolor indices that need a second texture, one bit each
	 */
	ShadowTargets(ShadowSettings settings, int[] colorTargets, int alternates) {
		int colorCount = colorTargets.length;
		GpuDevice device = RenderSystem.getDevice();
		this.resolution = settings.resolution;
		this.depth = device.createTexture(() -> "ReShader shadowtex0", USAGE, GpuFormat.D32_FLOAT, this.resolution, this.resolution, 1, 1);
		this.depthView = device.createTextureView(this.depth);
		this.depthOpaque = device.createTexture(() -> "ReShader shadowtex1", USAGE, GpuFormat.D32_FLOAT, this.resolution, this.resolution, 1, 1);
		this.depthOpaqueView = device.createTextureView(this.depthOpaque);

		this.color = new GpuTexture[colorCount];
		this.colorView = new GpuTextureView[colorCount];
		this.alternate = new GpuTexture[colorCount];
		this.alternateView = new GpuTextureView[colorCount];
		for (int i = 0; i < colorCount; i++) {
			final int index = colorTargets[i];
			GpuFormat format = settings.colorFormat[index];
			this.color[i] = device.createTexture(() -> "ReShader shadowcolor" + index, USAGE, format, this.resolution, this.resolution, 1, 1);
			this.colorView[i] = device.createTextureView(this.color[i]);
			if ((alternates >> index & 1) == 0) continue;
			this.alternate[i] = device.createTexture(() -> "ReShader shadowcolor" + index + " (alternate)", USAGE, format, this.resolution, this.resolution, 1, 1);
			this.alternateView[i] = device.createTextureView(this.alternate[i]);
		}
	}

	/** Makes what was drawn into the second texture of a colour target the target's contents. */
	void flip(int slot) {
		GpuTexture texture = this.color[slot];
		GpuTextureView view = this.colorView[slot];
		this.color[slot] = this.alternate[slot];
		this.colorView[slot] = this.alternateView[slot];
		this.alternate[slot] = texture;
		this.alternateView[slot] = view;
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
			if (this.alternate[i] == null) continue;
			this.alternateView[i].close();
			this.alternate[i].close();
		}
	}
}
