package dev.reshader.uniform;

/**
 * The fixed set of uniforms ReShader provides to every pack program through one shared
 * std140 uniform block ("RsFrame"). The layout is identical for all programs, so a single
 * buffer written once per frame serves every pass.
 */
public final class BuiltinUniforms {
	public static final String BLOCK_NAME = "RsFrame";
	public static final UniformBlock BLOCK = new UniformBlock(BLOCK_NAME, "rs_f_");

	static {
		// Largest alignment first keeps the block free of padding holes.
		for (String n : new String[]{
			"gbufferModelView", "gbufferModelViewInverse", "gbufferPreviousModelView",
			"gbufferProjection", "gbufferProjectionInverse", "gbufferPreviousProjection",
			"shadowProjection", "shadowProjectionInverse", "shadowModelView", "shadowModelViewInverse",
			// View space of the player camera to shadow view space; used by the shadow pass itself.
			"rsShadowFromView",
			// What the game adds to its projection for view bobbing, moved to the model view for packs.
			"rsViewBob", "rsViewBobInverse",
			// Where the terrain drawn ends in 64 directions, sixteen each: see lib/fog.glsl of Pumice.
			"reshaderTerrainEnd0", "reshaderTerrainEnd1", "reshaderTerrainEnd2", "reshaderTerrainEnd3",
		}) {
			add(n, "mat4");
		}

		add("lightningBoltPosition", "vec4");
		add("spriteBounds", "vec4");

		// vec3 followed by a scalar packs into 16 bytes.
		add("sunPosition", "vec3"); add("sunAngle", "float");
		add("moonPosition", "vec3"); add("shadowAngle", "float");
		add("shadowLightPosition", "vec3"); add("rainStrength", "float");
		add("upPosition", "vec3"); add("wetness", "float");
		add("cameraPosition", "vec3"); add("frameTimeCounter", "float");
		add("previousCameraPosition", "vec3"); add("frameTime", "float");
		add("cameraPositionFract", "vec3"); add("viewWidth", "float");
		add("previousCameraPositionFract", "vec3"); add("viewHeight", "float");
		add("cameraPositionInt", "ivec3"); add("worldTime", "int");
		add("previousCameraPositionInt", "ivec3"); add("worldDay", "int");
		add("eyePosition", "vec3"); add("aspectRatio", "float");
		add("relativeEyePosition", "vec3"); add("near", "float");
		add("playerBodyVector", "vec3"); add("far", "float");
		add("playerLookVector", "vec3"); add("eyeAltitude", "float");
		add("fogColor", "vec3"); add("fogStart", "float");
		add("skyColor", "vec3"); add("fogEnd", "float");
		add("heldBlockLightColor", "vec3"); add("cloudTime", "float");
		add("heldBlockLightColor2", "vec3"); add("endFlashIntensity", "float");
		add("endFlashPosition", "vec3"); add("glintAlpha", "float");
		add("currentDate", "ivec3"); add("currentSelectedBlockId", "int");
		add("currentTime", "ivec3"); add("vehicleId", "int");
		add("currentSelectedBlockPos", "vec3"); add("moonBrightness", "float");

		add("currentYearTime", "ivec2");
		add("eyeBrightness", "ivec2");
		add("eyeBrightnessSmooth", "ivec2");
		add("atlasSize", "ivec2");
		add("terrainTextureSize", "ivec2");

		for (String n : new String[]{
			"fogDensity", "nightVision", "blindness", "darknessFactor", "darknessLightFactor", "screenBrightness",
			"centerDepthSmooth", "playerMood", "constantMood", "thunderStrength", "cloudHeight", "ambientLight",
			"rainfall", "temperature", "currentPlayerHealth", "maxPlayerHealth", "currentPlayerHunger",
			"maxPlayerHunger", "currentPlayerAir", "maxPlayerAir", "currentPlayerArmor", "maxPlayerArmor",
			"pixelSizeX", "pixelSizeY",
			// 1 while the game draws clouds, for a pack that draws them in its place.
			"reshaderClouds",
			// How far the water that mirrors distant terrain (sampler reshaderMirror) lies above the camera.
			"reshaderMirrorLevel",
		}) {
			add(n, "float");
		}

		for (String n : new String[]{
			"frameCounter", "moonPhase", "isEyeInWater", "heldItemId", "heldItemId2", "heldBlockLightValue",
			"heldBlockLightValue2", "fogMode", "fogShape", "hideGUI", "renderStage", "terrainIconSize",
			"bedrockLevel", "heightLimit", "logicalHeightLimit", "biome", "biome_category", "biome_precipitation",
			"currentColorSpace", "rsDebug",
		}) {
			add(n, "int");
		}

		for (String n : new String[]{
			"hasCeiling", "hasSkylight", "is_sneaking", "is_sprinting", "is_hurt", "is_invisible", "is_burning",
			"is_on_ground", "firstPersonCamera", "isSpectator", "isRightHanded", "isRiding", "isElytraFlying",
			"inSwimmingAnimation", "is_swimming", "is_gliding",
		}) {
			add(n, "bool");
		}

	}

	private BuiltinUniforms() {
	}

	private static void add(String name, String type) {
		BLOCK.add(name, type);
	}

	public static UniformBlock.Entry get(String name) {
		return BLOCK.get(name);
	}

	public static boolean contains(String name) {
		return BLOCK.contains(name);
	}

	/** Byte size of the block (multiple of 16). */
	public static int blockSize() {
		return BLOCK.byteSize();
	}

	public static int offsetOf(String name) {
		return BLOCK.offsetOf(name);
	}
}
