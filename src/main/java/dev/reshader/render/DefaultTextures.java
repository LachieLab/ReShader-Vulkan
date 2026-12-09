package dev.reshader.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.reshader.ReShader;
import dev.reshader.pack.ShaderPack;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Constant textures: fallbacks for missing inputs, the noise texture and pack-supplied images. */
public final class DefaultTextures implements AutoCloseable {
	/** COPY_DST | TEXTURE_BINDING */
	private static final int USAGE = 5;

	private final List<AutoCloseable> resources = new ArrayList<>();
	private final Map<String, GpuTextureView> packTextures = new HashMap<>();

	public final GpuTextureView white;
	public final GpuTextureView black;
	public final GpuTextureView flatNormal;
	private GpuTextureView noise;

	public DefaultTextures() {
		this.white = this.solid("white", 0xFFFFFFFF);
		this.black = this.solid("black", 0x00000000);
		// Tangent-space normal pointing straight out, full ambient occlusion channel.
		this.flatNormal = this.solid("flat normal", 0xFFFF8080);
	}

	private GpuTextureView solid(String label, int abgr) {
		ByteBuffer pixels = MemoryUtil.memAlloc(4);
		pixels.putInt(0, abgr);
		try {
			return this.upload("ReShader " + label, 1, 1, pixels);
		} finally {
			MemoryUtil.memFree(pixels);
		}
	}

	private GpuTextureView upload(String label, int width, int height, ByteBuffer rgba) {
		GpuDevice device = RenderSystem.getDevice();
		GpuTexture texture = device.createTexture(() -> label, USAGE, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
		device.createCommandEncoder().writeToTexture(texture, rgba, 0, 0, 0, 0, width, height);
		GpuTextureView view = device.createTextureView(texture);
		this.resources.add(view::close);
		this.resources.add(texture::close);
		return view;
	}

	/** Random RGBA noise, as the pack format specifies when the pack ships no noise image. */
	public GpuTextureView noise(int resolution) {
		if (this.noise == null) {
			int size = Math.max(1, Math.min(2048, resolution));
			ByteBuffer pixels = MemoryUtil.memAlloc(size * size * 4);
			Random random = new Random(0L);
			byte[] row = new byte[size * 4];
			for (int y = 0; y < size; y++) {
				random.nextBytes(row);
				pixels.put(y * size * 4, row);
			}
			try {
				this.noise = this.upload("ReShader noise", size, size, pixels);
			} finally {
				MemoryUtil.memFree(pixels);
			}
		}
		return this.noise;
	}

	public void setNoise(GpuTextureView view) {
		this.noise = view;
	}

	/** An image previously loaded with {@link #packTexture}, or null. Safe to call inside a render pass. */
	public GpuTextureView loadedPackTexture(String path) {
		return this.packTextures.get(path);
	}

	/**
	 * Loads an image from the pack, or returns null when it is missing or unreadable. Uploads
	 * the image, so it must not be called while a render pass is open.
	 */
	public GpuTextureView packTexture(ShaderPack pack, String path) {
		if (this.packTextures.containsKey(path)) return this.packTextures.get(path);

		GpuTextureView view = null;
		try {
			byte[] bytes = pack.source().readBytes(path);
			if (bytes != null) {
				try (NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes))) {
					GpuDevice device = RenderSystem.getDevice();
					GpuTexture texture = device.createTexture(() -> "ReShader " + path, USAGE, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
					device.createCommandEncoder().writeToTexture(texture, image);
					view = device.createTextureView(texture);
					GpuTextureView v = view;
					this.resources.add(v::close);
					this.resources.add(texture::close);
				}
			}
		} catch (Exception e) {
			ReShader.LOGGER.warn("Could not load pack texture {}: {}", path, e.toString());
		}

		this.packTextures.put(path, view);
		return view;
	}

	@Override
	public void close() {
		for (AutoCloseable r : this.resources) {
			try {
				r.close();
			} catch (Exception ignored) {
			}
		}
		this.resources.clear();
		this.packTextures.clear();
	}
}
