package dev.reshader.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.reshader.ReShader;
import dev.reshader.compat.ScoriaCompat;
import dev.reshader.dev.DevHarness;
import dev.reshader.dev.Profile;
import dev.reshader.glsl.ClipSpace;
import dev.reshader.mixin.ItemStackRenderStateAccessor;
import dev.reshader.mixin.LayerRenderStateAccessor;
import dev.reshader.pack.IdMap;
import dev.reshader.pack.PackDirectives;
import dev.reshader.pack.ShaderPack;
import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * Entry points called from the mixins. Tracks where in the frame the game is and redirects
 * world rendering into the active shader pack's pipeline.
 */
public final class ShaderRenderer {
	private static final int ALL_HANDS = 0, SOLID_HANDS = 1, TRANSLUCENT_HANDS = 2;

	private static ShaderPack pack;
	private static WorldPipeline world;
	private static String worldKey;

	/** Pipeline used by the frame in flight; stays valid even if shaders get disabled mid-frame. */
	private static WorldPipeline frame;
	private static boolean failed;
	private static Phase phase = Phase.OTHER;
	private static PassContext pendingContext;
	private static GpuTextureView sceneDepth;
	private static int failureDumps;
	private static volatile String failure;
	private static boolean renderingShadows;
	/** Which of the two hands a hand pass draws: all of them, those holding something solid, or the others. */
	private static int hands = ALL_HANDS;
	/** Whether this frame's solid hands were drawn ahead of the deferred programs. */
	private static boolean solidHandsDrawn;
	private static volatile boolean flatBlockShading;

	/**
	 * Diagnostics: name of the last full-screen program to run ("gbuffers" runs none), and the
	 * colour target to show instead of the final pass (-1 for normal output).
	 */
	public static volatile String debugStopAfter = System.getProperty("reshader.debug.stop", "");
	public static volatile int debugShowTarget = Integer.getInteger("reshader.debug.show", -1);
	/** Diagnostics: value of the {@code rsDebug} uniform, for probes added to a pack under test. */
	public static volatile int debugValue = Integer.getInteger("reshader.debug.value", 0);

	private ShaderRenderer() {
	}

	// ------------------------------------------------------------------------------------------
	// Pack management
	// ------------------------------------------------------------------------------------------

	public static boolean isEnabled() {
		return pack != null && !failed;
	}

	public static boolean isRenderingWorld() {
		return frame != null;
	}

	/** The colour of the game's fog this frame; only while {@link #isRenderingWorld()}. */
	public static Vector4f fogColor() {
		return frame.fogColor();
	}

	public static ShaderPack pack() {
		return pack;
	}

	/** Replaces the active pack. Must be called on the render thread, outside world rendering. */
	public static void setPack(ShaderPack newPack) {
		RenderSystem.assertOnRenderThread();
		closeWorld();
		if (pack != null) pack.close();
		pack = newPack;
		failed = false;
		failure = null;
		if (newPack != null && !newPack.missingFeatures().isEmpty()) {
			// The pack says itself that it cannot do without these; drawing it anyway shows something broken.
			failed = true;
			failure = "it needs " + inWords(newPack.missingFeatures()) + ", which the game's Vulkan renderer does not offer";
			ReShader.LOGGER.warn("Shader pack {} is not used: {}", newPack.name(), failure);
		}
		Object oldIds = BlockIds.blocks();
		boolean oldShading = flatBlockShading;
		loadIds(newPack);
		flatBlockShading = isEnabled() && !newPack.directives().flag("oldLighting", false);
		// Both are part of the chunk meshes, which would go on telling this pack what the last one called water.
		if (flatBlockShading != oldShading || !BlockIds.blocks().equals(oldIds)) TerrainFormat.requestRebuild();
		TerrainFormat.request(isEnabled());
	}

	private static String inWords(Set<String> features) {
		List<String> names = features.stream().map(PackDirectives::describeFeature).sorted().toList();
		if (names.size() == 1) return names.get(0);
		return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
	}

	/** Why the current pack was switched off, or null while it works (or none is loaded). */
	public static String failure() {
		return failure;
	}

	/** Whether block meshes are built without the game's fixed per-face brightness. */
	public static boolean flatBlockShading() {
		return flatBlockShading;
	}

	private static void loadIds(ShaderPack newPack) {
		BlockIds.clear();
		if (newPack == null) return;
		try {
			BlockIds.load(
				IdMap.parse(newPack.properties("block.properties"), "block"),
				IdMap.parse(newPack.properties("item.properties"), "item"),
				IdMap.parse(newPack.properties("entity.properties"), "entity")
			);
		} catch (RuntimeException e) {
			ReShader.LOGGER.warn("Could not read the pack's id maps", e);
		}
	}

	private static void closeWorld() {
		if (world != null) {
			try {
				world.close();
			} catch (RuntimeException e) {
				ReShader.LOGGER.warn("Error while releasing shader pack resources", e);
			}
		}
		world = null;
		worldKey = null;
	}

	/** Drops compiled programs and targets; they are rebuilt on the next frame. */
	public static void invalidate() {
		closeWorld();
	}

	private static void fail(String what, Throwable error) {
		ReShader.LOGGER.error("Shader pack disabled: {}", what, error);
		failed = true;
		String detail = error == null || error.getMessage() == null ? "" : error.getMessage().strip();
		int line = detail.indexOf('\n');
		if (line >= 0) detail = detail.substring(0, line);
		if (detail.length() > 160) detail = detail.substring(0, 160) + "...";
		failure = detail.isEmpty() ? what : what + ": " + detail;
		flatBlockShading = false;
		TerrainFormat.request(false);
	}

	/** Diagnostics: write every translated program to logs/reshader. */
	static final boolean DUMP_ALL = Boolean.getBoolean("reshader.debug.dump");

	static void dumpFailure(String name, String vertex, String fragment) {
		if (!DUMP_ALL && failureDumps++ >= 40) return;
		try {
			Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("logs").resolve("reshader");
			Files.createDirectories(dir);
			String clean = name.replaceAll("[^a-zA-Z0-9._-]", "_");
			Files.writeString(dir.resolve(clean + ".vsh"), vertex);
			Files.writeString(dir.resolve(clean + ".fsh"), fragment);
		} catch (Exception ignored) {
		}
	}

	// ------------------------------------------------------------------------------------------
	// Frame hooks
	// ------------------------------------------------------------------------------------------

	public static void beginWorld(GameRenderer gameRenderer, Matrix4f projection) {
		Profile.frame();
		frame = null;
		pendingContext = null;
		hands = ALL_HANDS;
		solidHandsDrawn = false;
		if (!isEnabled()) return;

		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		RenderTarget main = gameRenderer.mainRenderTarget();
		if (level == null || main.getColorTexture() == null || main.getDepthTextureView() == null) return;

		try {
			String folder = pack.dimensionFolder(level.dimension().identifier().toString());
			String key = folder + "@" + main.getColorTexture().getFormat();
			if (world == null || !key.equals(worldKey)) {
				closeWorld();
				world = new WorldPipeline(pack, folder, main.getColorTexture().getFormat());
				worldKey = key;
			}

			long started = Profile.start();
			world.beginFrame(gameRenderer, projection, main.width, main.height);
			Profile.end(Profile.BEGIN_FRAME, started);
			sceneDepth = main.getDepthTextureView();
			phase = Phase.SKY;
			frame = world;
		} catch (Throwable t) {
			frame = null;
			fail("could not set up the frame", t);
		}
	}

	private static Phase phaseFor(String label) {
		return switch (label) {
			case "Sky" -> Phase.SKY;
			case "Scoria distant terrain", "Scoria distant terrain, second step" -> Phase.SOLID;
			case "Main", "Solid" -> phase == Phase.TRANSLUCENT ? Phase.TRANSLUCENT : Phase.SOLID;
			case "Item in hand" -> hands == TRANSLUCENT_HANDS ? Phase.HAND_TRANSLUCENT : Phase.HAND;
			default -> Phase.OTHER;
		};
	}

	/** Redirects passes that draw the world into the game's main target to the pack's targets. */
	public static RenderPassDescriptor redirectPass(RenderPassDescriptor descriptor) {
		pendingContext = null;
		WorldPipeline pipeline = frame;
		if (pipeline == null) return descriptor;

		List<RenderPassDescriptor.Attachment<Optional<Vector4fc>>> colors = descriptor.colorAttachments();
		if (colors.size() != 1 || colors.get(0) == null) return descriptor;

		GpuTexture mainColor = Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture();
		if (colors.get(0).textureView().texture() != mainColor) return descriptor;

		Phase passPhase = phaseFor(descriptor.label().get());
		RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(descriptor.label());
		GpuTextureView[] attachments = pipeline.geometryAttachments(passPhase);
		// What a prepare pass has drawn is the background from then on.
		boolean background = pipeline.geometryStartsWithScene(passPhase) && !pipeline.hasPrepare();
		for (int slot = 0; slot < attachments.length; slot++) {
			builder.withColorAttachment(attachments[slot], slot == 0 && background ? colors.get(0).clearValue() : Optional.empty());
		}
		RenderPassDescriptor.Attachment<OptionalDouble> depth = descriptor.depthAttachment();
		if (depth != null) builder.withDepthAttachment(depth.textureView(), depth.clearValue());
		builder.withRenderArea(descriptor.renderArea());

		phase = passPhase;
		pendingContext = new PassContext(passPhase, pipeline);
		return builder.build();
	}

	public static void onPassCreated(RenderPass pass) {
		PassContext context = pendingContext;
		if (context == null) return;
		pendingContext = null;
		if (pass instanceof PassExt ext) ext.reshader$setContext(context);
	}

	/**
	 * Pipelines bound outside the passes ReShader manages are used as they are, except that chunk
	 * meshes in the extended format need a pipeline that knows their vertex layout.
	 */
	public static CompiledRenderPipeline swapUnmanaged(CompiledRenderPipeline pipeline) {
		if (!TerrainFormat.isActive() || !(pipeline instanceof PipelineExt ext)) return pipeline;
		PipelineInfo info = ext.reshader$info();
		if (info == null) return pipeline;
		if (info.chunks == 0) info.chunks = (byte) (WorldPipeline.drawsChunks(info.source) ? 1 : 2);
		if (info.chunks != 1) return pipeline;

		try {
			if (info.extended == null) info.extended = WorldPipeline.withExtendedTerrain(info);
			return info.extended != null ? info.extended : pipeline;
		} catch (RuntimeException e) {
			fail("could not rebuild pipeline " + info.source.getLocation(), e);
			return pipeline;
		}
	}

	public static CompiledRenderPipeline swapPipeline(PassContext context, RenderPass pass, CompiledRenderPipeline pipeline) {
		context.overlay = null;
		if (!(pipeline instanceof PipelineExt ext)) return pipeline;
		PipelineInfo info = ext.reshader$info();
		if (info == null) return pipeline;

		long started = Profile.start();
		try {
			Variant variant = context.pipeline.variantFor(info, context.phase);
			if (variant.bindings != 0L) context.pipeline.bindForGeometry(pass, context, variant.bindings);
			context.overlay = variant.overlay;
			Profile.end(Profile.SWAP_PIPELINE, started);
			return variant.pipeline;
		} catch (RuntimeException e) {
			fail("could not prepare pipeline " + info.source.getLocation(), e);
			return context.pipeline.fallbackPipeline(info.source, context.phase);
		}
	}

	/**
	 * The pipeline that draws the enchantment glint over what the pass has just drawn, with all it reads bound.
	 *
	 * @return null when there is nothing to add
	 */
	public static CompiledRenderPipeline glintOverlay(PassContext context, RenderPass pass) {
		Variant overlay = context.overlay;
		if (overlay == null) return null;
		try {
			if (overlay.bindings != 0L) context.pipeline.bindForGeometry(pass, context, overlay.bindings);
			return overlay.pipeline;
		} catch (RuntimeException e) {
			context.overlay = null;
			fail("could not prepare the enchantment glint", e);
			return null;
		}
	}

	/** Called before the main pass is opened; draws the pack's shadow map and runs its prepare passes. */
	public static void renderShadows(ShadowScene scene) {
		WorldPipeline pipeline = frame;
		if (pipeline == null) return;
		try {
			pipeline.runBegin();
		} catch (Throwable t) {
			fail("a begin pass failed", t);
		}
		if (frame != pipeline) return;
		renderingShadows = true;
		try {
			pipeline.renderShadows(scene);
		} catch (Throwable t) {
			fail("the shadow pass failed", t);
		} finally {
			renderingShadows = false;
		}

		if (frame != pipeline) return;
		try {
			pipeline.runPrepare();
		} catch (Throwable t) {
			fail("a prepare pass failed", t);
		}
	}

	/** Whether the geometry being submitted right now is drawn into the shadow map. */
	public static boolean isRenderingShadows() {
		return renderingShadows;
	}

	/** Which entities the active pack draws into its shadow map; one of the {@link ShadowCasters} modes. */
	public static int shadowEntityMode() {
		WorldPipeline pipeline = world;
		return pipeline == null || !isEnabled() ? ShadowCasters.NONE : pipeline.shadowEntityMode();
	}

	/** The volume the last shadow map covered, or null when there was none. */
	public static Frustum shadowFrustum() {
		WorldPipeline pipeline = world;
		return pipeline == null ? null : pipeline.shadowFrustum();
	}

	/** Tells which boxes the last shadow map had use for, or null when there was none. */
	public static ShadowCuller shadowCuller() {
		WorldPipeline pipeline = world;
		return pipeline == null ? null : pipeline.shadowCuller();
	}

	/** What building pipelines has cost since the game started. */
	public static String buildStats() {
		return WorldPipeline.buildStats();
	}

	/** How many chunk sections went into the last shadow map. */
	public static int shadowSectionCount() {
		WorldPipeline pipeline = world;
		return pipeline == null ? 0 : pipeline.shadowSectionCount();
	}

	public static double shadowEntityDistance() {
		WorldPipeline pipeline = world;
		return pipeline == null ? 0.0 : pipeline.shadowEntityDistance();
	}

	/** The active pack's sunPathRotation, in degrees. */
	public static float sunPathRotation() {
		WorldPipeline pipeline = world;
		return pipeline == null ? 0.0f : pipeline.sunPathRotation();
	}

	/** Whether chunk sections outside the camera's view are needed as shadow casters. */
	public static boolean wantsShadowTerrain() {
		return isEnabled() && world != null && world.hasShadowPass();
	}

	/**
	 * Called with the opaque geometry pass right before translucent geometry is drawn. Ends it,
	 * runs the deferred programs and returns a fresh pass for the translucent geometry.
	 */
	public static RenderPass beginTranslucent(RenderPass opaquePass) {
		WorldPipeline pipeline = frame;
		if (pipeline == null) return opaquePass;

		try {
			opaquePass.close();
			long started = Profile.start();
			drawSolidHands(pipeline);
			Profile.end(Profile.HANDS, started);
			started = Profile.start();
			pipeline.runDeferred(sceneDepth);
			Profile.end(Profile.DEFERRED, started);
		} catch (Throwable t) {
			fail("deferred passes failed", t);
		}

		phase = Phase.TRANSLUCENT;
		RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		RenderPass pass = RenderSystem.getDevice()
			.createCommandEncoder()
			.createRenderPass(() -> "Main", main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty());
		RenderSystem.bindDefaultUniforms(pass);
		// Distant water waits for this: the pack's programs that ran just now take what is solid, and water reads what they made.
		if (ScoriaCompat.drawSeenThrough(pass)) RenderSystem.bindDefaultUniforms(pass);
		return pass;
	}

	/**
	 * Packs light the solid hands with everything else that is solid, in their deferred programs, so those are
	 * drawn here rather than after the level, where the game draws them. A hand holding a see-through block waits.
	 */
	private static void drawSolidHands(WorldPipeline pipeline) {
		pipeline.keepDepthWithoutHands(sceneDepth);
		hands = SOLID_HANDS;
		try {
			((HandDrawer) Minecraft.getInstance().gameRenderer).reshader$drawHands();
			solidHandsDrawn = true;
		} catch (RuntimeException e) {
			// They are drawn after the level instead, as the game does it.
			if (!earlyHandsFailed) ReShader.LOGGER.warn("Could not draw the hands ahead of the deferred programs", e);
			earlyHandsFailed = true;
		} finally {
			hands = ALL_HANDS;
			pendingContext = null;
		}
	}

	/** Said once: what stops the hands from being drawn early does so every frame. */
	private static boolean earlyHandsFailed;
	private static FeatureRenderDispatcher earlyHandDispatcher;

	/** The dispatcher that takes over while the hands are drawn in the middle of the level; null at any other time. */
	public static FeatureRenderDispatcher earlyHandDispatcher() {
		return earlyHandDispatcher;
	}

	public static void setEarlyHandDispatcher(FeatureRenderDispatcher dispatcher) {
		earlyHandDispatcher = dispatcher;
	}

	/** Called before the game draws the hands, after the level. */
	public static void beginLateHands() {
		hands = frame != null && solidHandsDrawn ? TRANSLUCENT_HANDS : ALL_HANDS;
	}

	/** Whether the hand pass being drawn includes the hand that holds this item. */
	public static boolean drawsHand(ItemStack stack, ItemStackRenderState state) {
		return hands == ALL_HANDS || (hands == TRANSLUCENT_HANDS) == holdsTranslucentBlock(stack, state);
	}

	private static boolean holdsTranslucentBlock(ItemStack stack, ItemStackRenderState state) {
		if (!(stack.getItem() instanceof BlockItem)) return false;
		ItemStackRenderState.LayerRenderState[] layers = ((ItemStackRenderStateAccessor) state).reshader$layers();
		int count = Math.min(layers.length, ((ItemStackRenderStateAccessor) state).reshader$activeLayerCount());
		for (int i = 0; i < count; i++) {
			if (!((LayerRenderStateAccessor) layers[i]).reshader$quads().translucent().isEmpty()) return true;
		}
		return false;
	}

	public static void endTranslucent(RenderPass pass) {
		if (frame == null) return;
		// The caller's try-with-resources only knows about the pass it opened itself.
		pass.close();
		phase = Phase.OTHER;
	}

	/** Called once the world and the hand have been drawn. */
	public static void finishWorld() {
		hands = ALL_HANDS;
		WorldPipeline pipeline = frame;
		if (pipeline != null) {
			frame = null;
			pendingContext = null;
			phase = Phase.OTHER;

			try {
				RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
				long started = Profile.start();
				pipeline.runFinal(sceneDepth, main.getColorTextureView());
				Profile.end(Profile.FINAL, started);
			} catch (Throwable t) {
				fail("composite passes failed", t);
			}

			if (failed) closeWorld();
		}
		DevHarness.afterWorld();
	}

	/** Scales the hand's depth range so that it never intersects the world (MC_HAND_DEPTH). */
	public static Matrix4f handProjection(Matrix4f projection) {
		return ClipSpace.handDepth().mul(projection, projection);
	}
}
