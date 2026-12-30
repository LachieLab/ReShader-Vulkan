package dev.reshader.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.reshader.compat.ScoriaCompat;
import dev.reshader.terrain.BlockIds;
import dev.reshader.glsl.ClipSpace;
import dev.reshader.uniform.BuiltinUniforms;
import dev.reshader.uniform.UniformBlock;
import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Computes the per-frame values of the standard pack uniforms and uploads them as one uniform
 * block shared by every pack program.
 */
public final class FrameUniforms implements AutoCloseable {
	/** UNIFORM | COPY_DST */
	private static final int BUFFER_USAGE = 136;

	private static final UniformBlock BLOCK = BuiltinUniforms.BLOCK;

	private final ByteBuffer data = MemoryUtil.memCalloc(BLOCK.byteSize());
	private final GpuBuffer buffer;

	/** The camera's view with the game's view bobbing in it: what packs know as gbufferModelView. */
	public final Matrix4f modelView = new Matrix4f();
	/** The camera's plain projection, in OpenGL's clip space: gbufferProjection. */
	public final Matrix4f projection = new Matrix4f();
	/** The camera's rotation alone, which is the view the game's own matrices lead to. */
	public final Matrix4f viewRotation = new Matrix4f();
	/** View bobbing, hurt tilt and nausea: what the game adds to its projection, see {@link #update}. */
	private final Matrix4f bob = new Matrix4f();
	/** Where the terrain drawn ends in 64 directions, see {@link ScoriaCompat#reachAround}. */
	private final float[] terrainEnds = new float[64];
	private final Matrix4f previousModelView = new Matrix4f();
	private final Matrix4f previousProjection = new Matrix4f();
	private Vec3 previousCamera;
	private boolean hasPrevious;

	private int frameCounter;
	private float frameTimeCounter;
	private long lastFrameNanos;
	private float wetness;
	private float eyeBrightnessSmoothBlock;
	private float eyeBrightnessSmoothSky;
	private boolean smoothInitialised;

	public float sunPathRotation;
	/** Shadow map configuration, or null when the pack renders no shadows. */
	public ShadowSettings shadow;
	/** Valid after an update when {@link #shadow} is set; relative to {@link #cameraPos}. */
	public final Matrix4f shadowModelView = new Matrix4f();
	public final Matrix4f shadowProjection = new Matrix4f();
	public Vec3 cameraPos = Vec3.ZERO;
	public float wetnessHalflife = 600.0f;
	public float drynessHalflife = 200.0f;
	public float eyeBrightnessHalflife = 10.0f;
	public float centerDepthHalflife = 1.0f;
	/** The depth in the middle of the screen as last read; not a number while none was. */
	public float centerDepth = Float.NaN;
	private float centerDepthSmooth = Float.NaN;

	/** Values other parts of the renderer need after an update. */
	public final Vector4f fogColor = new Vector4f(0.0f, 0.0f, 0.0f, 1.0f);
	public float frameTime;

	public FrameUniforms() {
		this.buffer = RenderSystem.getDevice().createBuffer(() -> "ReShader frame uniforms", BUFFER_USAGE, BLOCK.byteSize());
	}

	public GpuBuffer buffer() {
		return this.buffer;
	}

	/** The CPU copy of the block; valid until the next update. */
	public ByteBuffer data() {
		return this.data;
	}

	private void put(String name, float value) {
		this.data.putFloat(BLOCK.offsetOf(name), value);
	}

	private void put(String name, int value) {
		this.data.putInt(BLOCK.offsetOf(name), value);
	}

	private void put(String name, boolean value) {
		this.data.putInt(BLOCK.offsetOf(name), value ? 1 : 0);
	}

	private void put(String name, float x, float y, float z) {
		int o = BLOCK.offsetOf(name);
		this.data.putFloat(o, x).putFloat(o + 4, y).putFloat(o + 8, z);
	}

	private void put(String name, int x, int y) {
		int o = BLOCK.offsetOf(name);
		this.data.putInt(o, x).putInt(o + 4, y);
	}

	private void put(String name, int x, int y, int z) {
		int o = BLOCK.offsetOf(name);
		this.data.putInt(o, x).putInt(o + 4, y).putInt(o + 8, z);
	}

	private void put(String name, Matrix4f matrix) {
		matrix.get(BLOCK.offsetOf(name), this.data);
	}

	private static float fract(double v) {
		return (float) (v - Math.floor(v));
	}

	/** Exponential smoothing with a half-life given in ticks (as the pack format defines it). */
	private static float smooth(float current, float target, float halflifeTicks, float frameSeconds) {
		if (halflifeTicks <= 0.0f) return target;
		float decay = (float) Math.pow(0.5, frameSeconds * 20.0f / halflifeTicks);
		return target + (current - target) * decay;
	}

	/**
	 * What the game multiplied its plain projection by to get the one it draws the level with.
	 *
	 * @param plain the camera's projection
	 * @param drawn the same with view bobbing, hurt tilt and nausea applied
	 * @param out receives the difference, the identity when there is none (or none that can be told)
	 * @return whether there is a difference
	 */
	static boolean viewBob(Matrix4fc plain, Matrix4fc drawn, Matrix4f out) {
		// In double precision: the inverse of a projection with a near plane of a few centimetres is not kind to floats.
		Matrix4d difference = new Matrix4d(plain).invert().mul(new Matrix4d(drawn));
		double[] m = difference.get(new double[16]);
		boolean finite = true, identity = true;
		for (int i = 0; i < 16; i++) {
			finite &= Double.isFinite(m[i]);
			identity &= Math.abs(m[i] - (i % 5 == 0 ? 1.0 : 0.0)) < 1.0e-7;
		}
		// Bobbing, tilt and warp never touch the last row; something else in the projection is left where it is.
		boolean affine = Math.abs(m[3]) < 1.0e-6 && Math.abs(m[7]) < 1.0e-6 && Math.abs(m[11]) < 1.0e-6 && Math.abs(m[15] - 1.0) < 1.0e-6;
		if (!finite || identity || !affine) {
			out.identity();
			return false;
		}
		difference.m03(0.0).m13(0.0).m23(0.0).m33(1.0);
		out.set(difference);
		return true;
	}

	/** The place of the End's flash in view space, 100 away like the sun's; the angles in degrees, turned as the game's sky does. */
	static Vector3f endFlashPosition(Matrix4fc modelView, float xAngle, float yAngle) {
		return new Matrix4f(modelView)
			.rotateY((float) Math.toRadians(180.0 - yAngle))
			.rotateX((float) Math.toRadians(-90.0 - xAngle))
			.transformDirection(new Vector3f(0.0f, 100.0f, 0.0f));
	}

	public void update(GameRenderer gameRenderer, Matrix4f gameProjection, int width, int height) {
		Minecraft mc = Minecraft.getInstance();
		LevelRenderState levelState = gameRenderer.gameRenderState().levelRenderState;
		CameraRenderState camera = levelState.cameraRenderState;
		SkyRenderState sky = levelState.skyRenderState;
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		float partialTick = levelState.worldPartialTicks;

		long now = System.nanoTime();
		this.frameTime = this.lastFrameNanos == 0L ? 0.016f : Math.min(1.0f, (now - this.lastFrameNanos) / 1.0e9f);
		this.lastFrameNanos = now;
		this.frameTimeCounter += this.frameTime;
		if (this.frameTimeCounter >= 3600.0f) this.frameTimeCounter -= 3600.0f;
		this.frameCounter = (this.frameCounter + 1) % 720720;

		// Matrices -----------------------------------------------------------------------------
		if (this.hasPrevious) {
			this.previousModelView.set(this.modelView);
			this.previousProjection.set(this.projection);
		}
		// The game puts the sway of walking, the tilt of being hurt and the warp of nausea into its projection
		// matrix. Packs take the projection for a plain perspective one (many read single elements of it to save
		// work), so here as in the pack format that part belongs to the model view, and the projection stays clean.
		this.viewRotation.set(camera.viewRotationMatrix);
		boolean bobbing = viewBob(camera.projectionMatrix, gameProjection, this.bob);
		this.bob.mul(this.viewRotation, this.modelView);
		ClipSpace.toGl().mul(bobbing ? camera.projectionMatrix : gameProjection, this.projection);
		if (!this.hasPrevious) {
			this.previousModelView.set(this.modelView);
			this.previousProjection.set(this.projection);
		}

		Matrix4f tmp = new Matrix4f();
		this.put("gbufferModelView", this.modelView);
		this.put("gbufferModelViewInverse", this.modelView.invert(tmp));
		this.put("gbufferPreviousModelView", this.previousModelView);
		this.put("gbufferProjection", this.projection);
		this.put("gbufferProjectionInverse", this.projection.invert(tmp));
		this.put("gbufferPreviousProjection", this.previousProjection);
		this.put("rsViewBob", this.bob);
		this.put("rsViewBobInverse", this.bob.invert(tmp));

		// Camera -------------------------------------------------------------------------------
		Vec3 pos = camera.pos;
		Vec3 prev = this.previousCamera == null ? pos : this.previousCamera;
		this.cameraPos = pos;
		this.put("cameraPosition", (float) pos.x, (float) pos.y, (float) pos.z);
		this.put("previousCameraPosition", (float) prev.x, (float) prev.y, (float) prev.z);
		this.put("cameraPositionFract", fract(pos.x), fract(pos.y), fract(pos.z));
		this.put("previousCameraPositionFract", fract(prev.x), fract(prev.y), fract(prev.z));
		this.put("cameraPositionInt", (int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z));
		this.put("previousCameraPositionInt", (int) Math.floor(prev.x), (int) Math.floor(prev.y), (int) Math.floor(prev.z));
		this.previousCamera = pos;
		this.hasPrevious = true;
		this.put("eyeAltitude", (float) pos.y);

		Entity cameraEntity = mc.getCameraEntity();
		if (cameraEntity != null) {
			Vec3 eye = cameraEntity.getEyePosition(partialTick);
			this.put("eyePosition", (float) eye.x, (float) eye.y, (float) eye.z);
			this.put("relativeEyePosition", (float) (pos.x - eye.x), (float) (pos.y - eye.y), (float) (pos.z - eye.z));
			Vec3 look = cameraEntity.getViewVector(partialTick);
			this.put("playerLookVector", (float) look.x, (float) look.y, (float) look.z);
			float yaw = (float) Math.toRadians(cameraEntity.getYRot());
			this.put("playerBodyVector", (float) -Math.sin(yaw), 0.0f, (float) Math.cos(yaw));
		}

		// View ---------------------------------------------------------------------------------
		this.put("viewWidth", (float) width);
		this.put("viewHeight", (float) height);
		this.put("aspectRatio", (float) width / (float) height);
		// Of the atlas of blocks, for every program: a texture of an entity's own is not told apart.
		GpuTexture atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTexture();
		this.put("atlasSize", atlas.getWidth(0), atlas.getHeight(0));
		this.put("pixelSizeX", 1.0f / width);
		this.put("pixelSizeY", 1.0f / height);
		this.put("near", 0.05f);
		this.put("far", Math.max(mc.options.getEffectiveRenderDistance() * 16.0f, ScoriaCompat.reach()));
		ScoriaCompat.reachAround(this.terrainEnds, mc.options.getEffectiveRenderDistance() * 16.0f);
		for (int i = 0; i < 4; i++) this.put("reshaderTerrainEnd" + i, tmp.set(this.terrainEnds, i * 16));
		this.put("reshaderMirrorLevel", ScoriaCompat.mirrorLevel(this.cameraPos.y));
		this.put("screenBrightness", mc.options.gamma().get().floatValue());
		this.put("hideGUI", gameRenderer.gameRenderState().guiRenderState.isHudHidden);

		// Time ---------------------------------------------------------------------------------
		this.put("frameCounter", this.frameCounter);
		this.put("frameTime", this.frameTime);
		this.put("frameTimeCounter", this.frameTimeCounter);
		long dayTime = level != null ? level.getDefaultClockTime() : 0L;
		this.put("worldTime", (int) Math.floorMod(dayTime, 24000L));
		this.put("worldDay", (int) Math.floorDiv(dayTime, 24000L));
		this.put("moonPhase", sky.moonPhase.ordinal());

		// Celestial bodies ---------------------------------------------------------------------
		float skyAngle = fract(sky.sunAngle / (2.0 * Math.PI));
		float sunAngle = skyAngle < 0.75f ? skyAngle + 0.25f : skyAngle - 0.75f;
		boolean day = sunAngle <= 0.5f;
		this.put("sunAngle", sunAngle);
		this.put("shadowAngle", day ? sunAngle : sunAngle - 0.5f);

		Matrix4f celestial = new Matrix4f(this.modelView)
			.rotateY((float) Math.toRadians(-90.0))
			.rotateZ((float) Math.toRadians(this.sunPathRotation))
			.rotateX(sky.sunAngle);
		Vector4f sun = celestial.transform(new Vector4f(0.0f, 100.0f, 0.0f, 0.0f));
		Vector4f moon = celestial.transform(new Vector4f(0.0f, -100.0f, 0.0f, 0.0f));
		Vector4f up = new Matrix4f(this.modelView).rotateY((float) Math.toRadians(-90.0)).transform(new Vector4f(0.0f, 100.0f, 0.0f, 0.0f));
		this.put("sunPosition", sun.x, sun.y, sun.z);
		this.put("moonPosition", moon.x, moon.y, moon.z);
		Vector4f light = day ? sun : moon;
		this.put("shadowLightPosition", light.x, light.y, light.z);
		this.put("upPosition", up.x, up.y, up.z);
		this.updateShadowMatrices(day ? sunAngle : sunAngle - 0.5f, pos, tmp);

		// Weather and environment --------------------------------------------------------------
		float rain = level != null ? level.getRainLevel(partialTick) : 0.0f;
		this.put("rainStrength", rain);
		this.put("thunderStrength", level != null ? level.getThunderLevel(partialTick) : 0.0f);
		this.wetness = this.smoothInitialised ? smooth(this.wetness, rain, rain > this.wetness ? this.wetnessHalflife : this.drynessHalflife, this.frameTime) : rain;
		this.put("wetness", this.wetness);

		Vector4f fog = camera.fogData.color;
		this.fogColor.set(fog.x, fog.y, fog.z, 1.0f);
		this.put("fogColor", fog.x, fog.y, fog.z);
		if (sky.skyColor != null) this.put("skyColor", sky.skyColor.x(), sky.skyColor.y(), sky.skyColor.z());
		this.put("fogStart", camera.fogData.environmentalStart);
		this.put("fogEnd", camera.fogData.environmentalEnd);
		this.put("fogDensity", 0.0f);
		this.put("fogMode", 9729);
		this.put("fogShape", 0);
		this.put("cloudHeight", levelState.cloudHeight);
		// How far the game's clouds have drifted, in blocks. Its pattern is 256 cells of 12 blocks wide, and starts over after as many.
		this.put("cloudTime", (levelState.gameTime % 102400L + partialTick) * 0.03f);
		this.put("reshaderClouds", GameClouds.drawnLastFrame() ? 1.0f : 0.0f);
		this.put("endFlashIntensity", sky.endFlashIntensity);
		// Where the game draws the flash in the sky of the End. Without a flash it is a direction all the same: packs normalize it.
		Vector3f flash = endFlashPosition(this.modelView, sky.endFlashXAngle, sky.endFlashYAngle);
		this.put("endFlashPosition", flash.x, flash.y, flash.z);

		FogType fogType = camera.fogType;
		this.put("isEyeInWater", fogType == FogType.WATER ? 1 : fogType == FogType.LAVA ? 2 : fogType == FogType.POWDER_SNOW ? 3 : 0);

		int blockLight = 0;
		int skyLight = 0;
		if (level != null && cameraEntity != null) {
			BlockPos eyePos = BlockPos.containing(cameraEntity.getEyePosition(partialTick));
			blockLight = level.getBrightness(LightLayer.BLOCK, eyePos) * 16;
			skyLight = level.getBrightness(LightLayer.SKY, eyePos) * 16;
		}
		this.put("eyeBrightness", blockLight, skyLight);
		if (this.smoothInitialised) {
			this.eyeBrightnessSmoothBlock = smooth(this.eyeBrightnessSmoothBlock, blockLight, this.eyeBrightnessHalflife, this.frameTime);
			this.eyeBrightnessSmoothSky = smooth(this.eyeBrightnessSmoothSky, skyLight, this.eyeBrightnessHalflife, this.frameTime);
		} else {
			this.eyeBrightnessSmoothBlock = blockLight;
			this.eyeBrightnessSmoothSky = skyLight;
		}
		this.put("eyeBrightnessSmooth", Math.round(this.eyeBrightnessSmoothBlock), Math.round(this.eyeBrightnessSmoothSky));
		this.smoothInitialised = true;
		if (!Float.isNaN(this.centerDepth)) {
			this.centerDepthSmooth = Float.isNaN(this.centerDepthSmooth) ? this.centerDepth : smooth(this.centerDepthSmooth, this.centerDepth, this.centerDepthHalflife, this.frameTime);
		}
		this.put("centerDepthSmooth", Float.isNaN(this.centerDepthSmooth) ? 1.0f : this.centerDepthSmooth);

		if (level != null) {
			BlockPos cameraBlock = BlockPos.containing(pos);
			Holder<Biome> biome = level.getBiome(cameraBlock);
			this.put("biome", BiomeInfo.id(biome));
			this.put("biome_category", BiomeInfo.category(biome));
			int precipitation = BiomeInfo.precipitation(level, biome, cameraBlock);
			this.put("biome_precipitation", precipitation);
			this.put("temperature", biome.value().getBaseTemperature());
			this.put("rainfall", precipitation == 0 ? 0.0f : 0.5f);

			this.put("hasCeiling", level.dimensionType().hasCeiling());
			this.put("hasSkylight", level.dimensionType().hasSkyLight());
			this.put("bedrockLevel", level.dimensionType().minY());
			this.put("heightLimit", level.dimensionType().height());
			this.put("logicalHeightLimit", level.dimensionType().logicalHeight());
			this.put("ambientLight", level.dimensionType().ambientLight());
		}

		// Player -------------------------------------------------------------------------------
		float nightVision = 0.0f;
		float blindness = 0.0f;
		float darkness = 0.0f;
		if (cameraEntity instanceof LivingEntity living) {
			MobEffectInstance nv = living.getEffect(MobEffects.NIGHT_VISION);
			if (nv != null) nightVision = nv.isInfiniteDuration() || nv.getDuration() > 200 ? 1.0f : 0.7f + (float) Math.sin((nv.getDuration() - partialTick) * Math.PI * 0.2) * 0.3f;
			MobEffectInstance blind = living.getEffect(MobEffects.BLINDNESS);
			if (blind != null) blindness = blind.isInfiniteDuration() ? 1.0f : Math.min(1.0f, blind.getDuration() / 20.0f);
			MobEffectInstance dark = living.getEffect(MobEffects.DARKNESS);
			if (dark != null) darkness = dark.getBlendFactor(living, partialTick);
		}
		this.put("nightVision", nightVision);
		this.put("blindness", blindness);
		this.put("darknessFactor", darkness);
		this.put("darknessLightFactor", darkness);

		if (player != null) {
			this.put("is_sneaking", player.isCrouching());
			this.put("is_sprinting", player.isSprinting());
			this.put("is_hurt", player.hurtTime > 0);
			this.put("is_invisible", player.isInvisible());
			this.put("is_burning", player.isOnFire());
			this.put("is_on_ground", player.onGround());
			this.put("currentPlayerHealth", player.getHealth() / Math.max(1.0f, player.getMaxHealth()));
			this.put("maxPlayerHealth", player.getMaxHealth());
			this.put("currentPlayerHunger", player.getFoodData().getFoodLevel() / 20.0f);
			this.put("maxPlayerHunger", 20.0f);
			this.put("currentPlayerAir", Math.max(0.0f, (float) player.getAirSupply() / Math.max(1, player.getMaxAirSupply())));
			this.put("maxPlayerAir", player.getMaxAirSupply());
			this.put("currentPlayerArmor", player.getArmorValue() / 50.0f);
			this.put("maxPlayerArmor", 50.0f);
		}

		this.putHeldItem(player, player == null ? ItemStack.EMPTY : player.getMainHandItem(), "heldItemId", "heldBlockLightValue", "heldBlockLightColor");
		this.putHeldItem(player, player == null ? ItemStack.EMPTY : player.getOffhandItem(), "heldItemId2", "heldBlockLightValue2", "heldBlockLightColor2");

		int selectedBlock = -1;
		if (level != null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			selectedBlock = BlockIds.block(level.getBlockState(hit.getBlockPos()));
		}
		this.put("currentSelectedBlockId", selectedBlock);

		Entity vehicle = player == null ? null : player.getVehicle();
		this.put("vehicleId", vehicle == null ? -1 : BlockIds.entity(vehicle.getType()));
		this.put("moonBrightness", 1.0f);
		this.put("glintAlpha", 1.0f);
		this.put("rsDebug", ShaderRenderer.debugValue);

		this.data.position(0).limit(BLOCK.byteSize());
		RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.buffer.slice(), this.data);
	}

	/**
	 * The light's view of the world: looking down the light direction at the camera position, with an
	 * orthographic projection covering the configured shadow distance. Matches the matrices Iris
	 * gives packs, so their shadow space maths keeps working unchanged.
	 */
	private void putHeldItem(LocalPlayer player, ItemStack stack, String idName, String lightName, String colorName) {
		int id = -1;
		int light = 0;
		Vector3f color = IrisItemLightProvider.DEFAULT_LIGHT_COLOR;
		if (player != null && !stack.isEmpty()) {
			id = BlockIds.item(stack.getItem());
			// Every item carries the provider (ItemMixin); mods override it for their own glowing items.
			if ((Object) stack.getItem() instanceof IrisItemLightProvider provider) {
				light = provider.getLightEmission(player, stack);
				Vector3f custom = provider.getLightColor(player, stack);
				if (custom != null) color = custom;
			}
		}
		this.put(idName, id);
		this.put(lightName, Math.clamp(light, 0, 15));
		this.put(colorName, color.x, color.y, color.z);
	}

	private void updateShadowMatrices(float shadowAngle, Vec3 camera, Matrix4f tmp) {
		ShadowSettings settings = this.shadow;
		float distance = settings != null ? settings.distance : 160.0f;
		float interval = settings != null ? settings.intervalSize : 2.0f;
		float near = settings != null ? settings.nearPlane : 0.05f;
		float far = settings != null ? settings.farPlane : 256.0f;

		float skyAngle = shadowAngle < 0.25f ? shadowAngle + 0.75f : shadowAngle - 0.25f;
		this.shadowModelView.identity()
			.translate(0.0f, 0.0f, -100.0f)
			.rotateX((float) Math.toRadians(90.0))
			.rotateZ((float) Math.toRadians(skyAngle * -360.0))
			.rotateX((float) Math.toRadians(this.sunPathRotation));

		if (Math.abs(interval) > 1.0e-6f) {
			float half = interval / 2.0f;
			this.shadowModelView.translate((float) camera.x % interval - half, (float) camera.y % interval - half, (float) camera.z % interval - half);
		}

		this.shadowProjection.set(
			1.0f / distance, 0.0f, 0.0f, 0.0f,
			0.0f, 1.0f / distance, 0.0f, 0.0f,
			0.0f, 0.0f, 2.0f / (near - far), 0.0f,
			0.0f, 0.0f, -(far + near) / (far - near), 1.0f
		);

		this.put("shadowModelView", this.shadowModelView);
		this.put("shadowModelViewInverse", this.shadowModelView.invert(tmp));
		this.put("shadowProjection", this.shadowProjection);
		this.put("shadowProjectionInverse", this.shadowProjection.invert(tmp));
		// From the view space the game's own matrices lead to, which has no view bobbing in it.
		this.put("rsShadowFromView", this.shadowModelView.mul(this.viewRotation.invert(tmp), new Matrix4f()));
	}

	@Override
	public void close() {
		this.buffer.close();
		MemoryUtil.memFree(this.data);
	}
}
