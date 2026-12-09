package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.joml.Vector4f;

/**
 * The colour targets a pack renders into (colortexN). Every target has a current texture and,
 * once a full-screen pass writes to it, an alternate one: full-screen passes read the current
 * texture, write the alternate and then swap the two.
 */
public final class RenderTargets implements AutoCloseable {
	/** COPY_DST | COPY_SRC | TEXTURE_BINDING | RENDER_ATTACHMENT */
	private static final int USAGE = 15;
	private static final Vector4f ZERO = new Vector4f(0.0f, 0.0f, 0.0f, 0.0f);

	public final int width;
	public final int height;
	private final TargetSettings settings;

	private final GpuTexture[][] textures = new GpuTexture[2][TargetSettings.COUNT];
	private final GpuTextureView[][] views = new GpuTextureView[2][TargetSettings.COUNT];
	private final int[] current = new int[TargetSettings.COUNT];
	/** Targets that have never been written still need defined contents. */
	private final boolean[][] fresh = new boolean[2][TargetSettings.COUNT];

	/** Scene depth converted to the OpenGL convention packs expect, without and with translucents. */
	private GpuTexture depthPreTexture;
	private GpuTextureView depthPreView;
	private GpuTexture depthFullTexture;
	private GpuTextureView depthFullView;

	public RenderTargets(int width, int height, TargetSettings settings) {
		this.width = width;
		this.height = height;
		this.settings = settings;
	}

	public GpuFormat format(int index) {
		return this.settings.format[index];
	}

	private GpuTextureView view(int side, int index) {
		GpuTextureView view = this.views[side][index];
		if (view == null) {
			GpuDevice device = RenderSystem.getDevice();
			final int s = side;
			GpuTexture texture = device.createTexture(() -> "ReShader colortex" + index + (s == 0 ? "" : " (alt)"), USAGE, this.settings.format[index], this.width, this.height, 1, 1);
			this.textures[side][index] = texture;
			view = device.createTextureView(texture);
			this.views[side][index] = view;
			this.fresh[side][index] = true;
		}
		return view;
	}

	/** The texture holding the target's latest contents. */
	public GpuTextureView current(int index) {
		return this.view(this.current[index], index);
	}

	/** The texture a full-screen pass writes when it draws to the target. */
	public GpuTextureView alternate(int index) {
		return this.view(1 - this.current[index], index);
	}

	public void flip(int index) {
		this.current[index] = 1 - this.current[index];
	}

	/**
	 * Gives newly allocated textures defined contents. Must be called outside a render pass.
	 */
	public void clearFresh(CommandEncoder encoder) {
		for (int side = 0; side < 2; side++) {
			for (int i = 0; i < TargetSettings.COUNT; i++) {
				if (!this.fresh[side][i]) continue;
				this.fresh[side][i] = false;
				if (!TargetSettings.isInteger(this.settings.format[i])) encoder.clearColorTexture(this.textures[side][i], ZERO);
			}
		}
	}

	public GpuTextureView depthPre() {
		if (this.depthPreView == null) {
			GpuDevice device = RenderSystem.getDevice();
			this.depthPreTexture = device.createTexture(() -> "ReShader depthtex1", USAGE, GpuFormat.R32_FLOAT, this.width, this.height, 1, 1);
			this.depthPreView = device.createTextureView(this.depthPreTexture);
		}
		return this.depthPreView;
	}

	public GpuTextureView depthFull() {
		if (this.depthFullView == null) {
			GpuDevice device = RenderSystem.getDevice();
			this.depthFullTexture = device.createTexture(() -> "ReShader depthtex0", USAGE, GpuFormat.R32_FLOAT, this.width, this.height, 1, 1);
			this.depthFullView = device.createTextureView(this.depthFullTexture);
		}
		return this.depthFullView;
	}

	@Override
	public void close() {
		for (int side = 0; side < 2; side++) {
			for (int i = 0; i < TargetSettings.COUNT; i++) {
				if (this.views[side][i] != null) this.views[side][i].close();
				if (this.textures[side][i] != null) this.textures[side][i].close();
				this.views[side][i] = null;
				this.textures[side][i] = null;
			}
		}
		if (this.depthPreView != null) this.depthPreView.close();
		if (this.depthPreTexture != null) this.depthPreTexture.close();
		if (this.depthFullView != null) this.depthFullView.close();
		if (this.depthFullTexture != null) this.depthFullTexture.close();
		this.depthPreView = null;
		this.depthFullView = null;
	}
}
