package dev.reshader.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.reshader.ReShader;
import dev.reshader.pack.ShaderPack;
import dev.reshader.pack.TextureDirective;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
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
	private final Map<String, PackTexture> packTextures = new HashMap<>();

	/**
	 * A texture a pack brings along, or one of the game's that it names. One of three dimensions is held as an
	 * atlas of its slices (see {@link RawPixels#atlas}); {@code depth} is zero for any other.
	 *
	 * @param view the pack's own texture, or null for one of the game's
	 * @param game the name of the game's texture, or null for one of the pack's
	 */
	public record PackTexture(GpuTextureView view, Identifier game, int width, int height, int depth, boolean blur, boolean clamp) {
		public boolean volume() {
			return this.depth > 0;
		}

		/** The game's texture as it is now: resource packs replace it under the same name. */
		public AbstractTexture gameTexture() {
			return this.game == null ? null : Minecraft.getInstance().getTextureManager().getTexture(this.game);
		}
	}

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

	/** A texture previously loaded with {@link #packTexture}, or null. Safe to call inside a render pass. */
	public PackTexture loadedPackTexture(String directive) {
		return this.packTextures.get(directive.trim());
	}

	/**
	 * Loads a texture of the pack as a property of {@code shaders.properties} describes it, or
	 * returns null when it is missing or unreadable. Uploads the texture, so it must not be called
	 * while a render pass is open.
	 */
	public PackTexture packTexture(ShaderPack pack, String directive) {
		String key = directive.trim();
		if (this.packTextures.containsKey(key)) return this.packTextures.get(key);

		PackTexture loaded = null;
		String path = TextureDirective.pathOf(key);
		try {
			TextureDirective parsed = TextureDirective.parse(key);
			if (parsed == null) throw new IllegalArgumentException("its description is not understood: " + key);
			Identifier game = path.contains(":") ? Identifier.tryParse(path) : null;
			byte[] bytes = game != null ? null : pack.source().readBytes(path);
			if (game != null) {
				// Asked for by name, as "minecraft:textures/environment/clouds.png". Asking the game for it here loads
				// it if need be; from then on it is only looked up.
				GpuTexture texture = Minecraft.getInstance().getTextureManager().getTexture(game).getTexture();
				loaded = new PackTexture(null, game, texture.getWidth(0), texture.getHeight(0), 0, false, false);
			} else if (bytes != null) {
				// As the pack format has it: plain pixel data is filtered and clamped unless said otherwise, images are neither.
				boolean blur = parsed.raw();
				boolean clamp = parsed.raw();
				String meta = pack.source().readText(path + ".mcmeta");
				if (meta != null) {
					try {
						JsonObject texture = JsonParser.parseString(meta).getAsJsonObject().getAsJsonObject("texture");
						if (texture != null && texture.has("blur")) blur = texture.get("blur").getAsBoolean();
						if (texture != null && texture.has("clamp")) clamp = texture.get("clamp").getAsBoolean();
					} catch (RuntimeException e) {
						ReShader.LOGGER.warn("Could not read {}.mcmeta: {}", path, e.toString());
					}
				}

				if (parsed.raw()) {
					RawPixels.Image image = RawPixels.decode(parsed, bytes);
					boolean volume = parsed.dimensions() == 3;
					if (volume) image = RawPixels.atlas(image, parsed.width(), parsed.height(), parsed.depth(), clamp);
					GpuTextureView view = this.upload("ReShader " + path, image);
					loaded = new PackTexture(view, null, parsed.width(), parsed.height(), volume ? parsed.depth() : 0, blur, clamp);
				} else {
					try (NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes))) {
						GpuDevice device = RenderSystem.getDevice();
						GpuTexture texture = device.createTexture(() -> "ReShader " + path, USAGE, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
						device.createCommandEncoder().writeToTexture(texture, image);
						GpuTextureView view = device.createTextureView(texture);
						this.resources.add(view::close);
						this.resources.add(texture::close);
						loaded = new PackTexture(view, null, image.getWidth(), image.getHeight(), 0, blur, clamp);
					}
				}
			}
		} catch (Exception e) {
			ReShader.LOGGER.warn("Could not load pack texture {}: {}", path, e.toString());
		}

		this.packTextures.put(key, loaded);
		return loaded;
	}

	private GpuTextureView upload(String label, RawPixels.Image image) {
		GpuFormat format = switch (image.kind()) {
			case UNORM8 -> image.channels() == 1 ? GpuFormat.R8_UNORM : image.channels() == 2 ? GpuFormat.RG8_UNORM : GpuFormat.RGBA8_UNORM;
			case SNORM8 -> image.channels() == 1 ? GpuFormat.R8_SNORM : image.channels() == 2 ? GpuFormat.RG8_SNORM : GpuFormat.RGBA8_SNORM;
			case UNORM16 -> image.channels() == 1 ? GpuFormat.R16_UNORM : image.channels() == 2 ? GpuFormat.RG16_UNORM : GpuFormat.RGBA16_UNORM;
			case SNORM16 -> image.channels() == 1 ? GpuFormat.R16_SNORM : image.channels() == 2 ? GpuFormat.RG16_SNORM : GpuFormat.RGBA16_SNORM;
			case FLOAT16 -> image.channels() == 1 ? GpuFormat.R16_FLOAT : image.channels() == 2 ? GpuFormat.RG16_FLOAT : GpuFormat.RGBA16_FLOAT;
			case FLOAT32 -> image.channels() == 1 ? GpuFormat.R32_FLOAT : image.channels() == 2 ? GpuFormat.RG32_FLOAT : GpuFormat.RGBA32_FLOAT;
		};

		GpuDevice device = RenderSystem.getDevice();
		GpuTexture texture = device.createTexture(() -> label, USAGE, format, image.width(), image.height(), 1, 1);
		ByteBuffer pixels = MemoryUtil.memAlloc(image.pixels().remaining());
		try {
			pixels.put(0, image.pixels(), image.pixels().position(), image.pixels().remaining());
			device.createCommandEncoder().writeToTexture(texture, pixels, 0, 0, 0, 0, image.width(), image.height());
		} finally {
			MemoryUtil.memFree(pixels);
		}
		GpuTextureView view = device.createTextureView(texture);
		this.resources.add(view::close);
		this.resources.add(texture::close);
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
