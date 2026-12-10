package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.reshader.pack.PackDirectives;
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
	private final GpuTextureView[][] mipViews = new GpuTextureView[2][TargetSettings.COUNT];
	private final GpuTextureView[][][] levelViews = new GpuTextureView[2][TargetSettings.COUNT][];
	private final int[] current = new int[TargetSettings.COUNT];
	/** Targets that have never been written still need defined contents. */
	private final boolean[][] fresh = new boolean[2][TargetSettings.COUNT];

	/** Scene depth converted to the OpenGL convention packs expect, without and with translucents. */
	private GpuTexture depthPreTexture;
	private GpuTextureView depthPreView;
	private GpuTexture depthFullTexture;
	private GpuTextureView depthFullView;
	private GpuTexture depthNoHandTexture;
	private GpuTextureView depthNoHandView;

	public RenderTargets(int width, int height, TargetSettings settings) {
		this.width = width;
		this.height = height;
		this.settings = settings;
	}

	/** A target's width: the view's, unless the pack gives the target a size of its own. */
	public int width(int index) {
		PackDirectives.BufferSize size = this.settings.size[index];
		if (size == null) return this.width;
		return Math.clamp(size.relative() ? Math.round(this.width * size.width()) : Math.round(size.width()), 1, 16384);
	}

	public int height(int index) {
		PackDirectives.BufferSize size = this.settings.size[index];
		if (size == null) return this.height;
		return Math.clamp(size.relative() ? Math.round(this.height * size.height()) : Math.round(size.height()), 1, 16384);
	}

	public GpuFormat format(int index) {
		return this.settings.format[index];
	}

	/**
	 * How many mip levels a target has: one, or where a program asks for mip levels, as many as halve both sides.
	 * The levels below that, where the shorter side stays at one texel, are left out: the game sizes a level by
	 * shifting alone, which makes them zero texels high, and a pass that draws to nothing is not valid.
	 */
	public int levels(int index) {
		if (!this.settings.mipmap[index] || TargetSettings.isInteger(this.settings.format[index])) return 1;
		return 32 - Integer.numberOfLeadingZeros(Math.max(1, Math.min(this.width(index), this.height(index))));
	}

	private GpuTextureView view(int side, int index) {
		GpuTextureView view = this.views[side][index];
		if (view == null) {
			GpuDevice device = RenderSystem.getDevice();
			final int s = side;
			int levels = this.levels(index);
			GpuTexture texture = device.createTexture(
				() -> "ReShader colortex" + index + (s == 0 ? "" : " (alt)"), USAGE, this.settings.format[index], this.width(index), this.height(index), 1, levels
			);
			this.textures[side][index] = texture;
			// Only a single level can be drawn to.
			view = levels == 1 ? device.createTextureView(texture) : device.createTextureView(texture, 0, 1);
			this.views[side][index] = view;
			this.fresh[side][index] = true;
		}
		return view;
	}

	/** The target's latest contents with all of its mip levels; the smaller ones are as {@link #level} left them. */
	public GpuTextureView mipped(int index) {
		int side = this.current[index];
		GpuTextureView base = this.view(side, index);
		if (this.levels(index) == 1) return base;
		if (this.mipViews[side][index] == null) this.mipViews[side][index] = RenderSystem.getDevice().createTextureView(this.textures[side][index]);
		return this.mipViews[side][index];
	}

	/** One mip level of the target's latest contents, to draw to or to read from. */
	public GpuTextureView level(int index, int level) {
		int side = this.current[index];
		GpuTextureView base = this.view(side, index);
		if (level == 0) return base;
		GpuTextureView[] levels = this.levelViews[side][index];
		if (levels == null) levels = this.levelViews[side][index] = new GpuTextureView[this.levels(index)];
		if (levels[level] == null) levels[level] = RenderSystem.getDevice().createTextureView(this.textures[side][index], level, 1);
		return levels[level];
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

	/** The depth of what is solid, without the hands: only made for packs that ask for it. */
	public GpuTextureView depthNoHand() {
		if (this.depthNoHandView == null) {
			GpuDevice device = RenderSystem.getDevice();
			this.depthNoHandTexture = device.createTexture(() -> "ReShader depthtex2", USAGE, GpuFormat.R32_FLOAT, this.width, this.height, 1, 1);
			this.depthNoHandView = device.createTextureView(this.depthNoHandTexture);
		}
		return this.depthNoHandView;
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
				if (this.mipViews[side][i] != null) this.mipViews[side][i].close();
				if (this.levelViews[side][i] != null) {
					for (GpuTextureView level : this.levelViews[side][i]) {
						if (level != null) level.close();
					}
				}
				this.mipViews[side][i] = null;
				this.levelViews[side][i] = null;
				if (this.textures[side][i] != null) this.textures[side][i].close();
				this.views[side][i] = null;
				this.textures[side][i] = null;
			}
		}
		if (this.depthPreView != null) this.depthPreView.close();
		if (this.depthPreTexture != null) this.depthPreTexture.close();
		if (this.depthFullView != null) this.depthFullView.close();
		if (this.depthFullTexture != null) this.depthFullTexture.close();
		if (this.depthNoHandView != null) this.depthNoHandView.close();
		if (this.depthNoHandTexture != null) this.depthNoHandTexture.close();
		this.depthPreView = null;
		this.depthFullView = null;
		this.depthNoHandView = null;
	}
}
