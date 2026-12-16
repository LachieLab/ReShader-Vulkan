package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.reshader.dev.Profile;
import dev.reshader.render.ShaderRenderer;
import dev.reshader.render.ShadowCasters;
import dev.reshader.render.ShadowCuller;
import dev.reshader.render.ShadowScene;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Unique;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SectionUpdateRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	/** Most meshes built per frame for sections only the shadow pass needs. */
	private static final int SHADOW_COMPILES_PER_FRAME = 32;

	/** Blocks added around an entity's box before asking whether its shadow can matter. */
	@Unique
	private static final float CASTER_ALLOWANCE = 4.0f;

	@Shadow
	@Final
	private LevelRenderer levelRenderer;

	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Shadow
	private ClientLevel level;

	@Shadow
	private SectionUpdateTracker sectionUpdateTracker;

	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	public abstract void allChanged();

	@Shadow
	private EntityRenderState extractEntity(Entity entity, float partialTickTime) {
		throw new AssertionError();
	}

	/** Ids of the entities the camera sees this frame. */
	@Unique
	private final IntOpenHashSet reshader$inView = new IntOpenHashSet();

	/**
	 * A change of the chunk vertex format invalidates every mesh and the buffers holding them, whose
	 * slots are sized for one format. The section dispatcher owns those buffers, so it is dropped
	 * along with the view area, and {@code allChanged} has both rebuilt in the new format.
	 * <p>
	 * Not {@code LevelRenderer.resetLevelRenderData()}: that also empties the occlusion graph's
	 * record of loaded chunks, which only refills as chunks load. Within a world nothing loads
	 * again, so after it no section was visible and none was rebuilt: the terrain vanished when
	 * shaders were switched on or off in a world (2026-12-16).
	 */
	@Inject(method = "extract", at = @At("HEAD"))
	private void reshader$applyTerrainFormat(CallbackInfo ci) {
		if (!TerrainFormat.applyRequest()) return;
		LevelRendererAccessor renderer = (LevelRendererAccessor) this.levelRenderer;
		ViewArea viewArea = renderer.reshader$viewArea();
		if (viewArea != null) viewArea.releaseAllBuffers();
		SectionRenderDispatcher dispatcher = this.levelRenderer.sectionRenderDispatcher();
		if (dispatcher != null) dispatcher.dispose();
		renderer.reshader$setViewArea(null);
		renderer.reshader$setSectionRenderDispatcher(null);
		this.allChanged();
	}

	/**
	 * The game only builds meshes for sections the camera can see. Shadow casters are often outside
	 * the view, so the sections the last shadow pass asked for are scheduled here as well.
	 */
	@Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities"))
	private void reshader$compileShadowCasters(CallbackInfo ci) {
		SectionUpdateTracker tracker = this.sectionUpdateTracker;
		ClientLevel level = this.level;
		if (tracker == null || level == null || !ShaderRenderer.wantsShadowTerrain()) return;

		List<SectionRenderDispatcher.RenderSection> sections = ((ShadowScene) this.levelRenderer).reshader$shadowSections();
		if (sections.isEmpty()) return;

		RenderRegionCache cache = null;
		int budget = SHADOW_COMPILES_PER_FRAME;
		for (int i = 0, n = sections.size(); i < n && budget > 0; i++) {
			SectionRenderDispatcher.RenderSection section = sections.get(i);
			long node = section.getSectionNode();
			SectionUpdateTracker.SectionDirtyState state = tracker.getDirtyState(node);
			if (state == null || !state.isDirty()) continue;
			if (section.sectionMesh.get() == CompiledSectionMesh.UNCOMPILED && !tracker.hasAllNeighbors(level, node)) continue;

			if (cache == null) cache = new RenderRegionCache();
			this.levelRenderState.sectionUpdateRenderStates.add(new SectionUpdateRenderState(node, state.isDirtyFromPlayer(), cache.createRegion(level, node)));
			state.setNotDirty();
			budget--;
		}
	}
	// ------------------------------------------------------------------------------------------
	// Shadow casters the camera does not see
	// ------------------------------------------------------------------------------------------

	@Inject(method = "extractVisibleEntities", at = @At("HEAD"))
	private void reshader$beginShadowCasters(CallbackInfo ci) {
		this.reshader$inView.clear();
		ShadowCasters.begin(ShaderRenderer.shadowEntityMode());
	}

	@WrapOperation(
		method = "extractVisibleEntities",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;")
	)
	private EntityRenderState reshader$noteInView(LevelExtractor self, Entity entity, float partialTicks, Operation<EntityRenderState> original) {
		if (ShadowCasters.mode() == ShadowCasters.ALL) this.reshader$inView.add(entity.getId());
		return original.call(self, entity, partialTicks);
	}

	/**
	 * The game extracts what the camera sees. A shadow map also needs the player in first person and,
	 * when the pack wants entity shadows, the entities around the view whose shadows can fall into it.
	 */
	@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	private void reshader$extractShadowCasters(Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState output, CallbackInfo ci) {
		int mode = ShadowCasters.mode();
		ClientLevel level = this.level;
		if (mode == ShadowCasters.NONE || level == null) return;

		TickRateManager tickRate = level.tickRateManager();
		LocalPlayer player = this.minecraft.player;
		long started = Profile.start();
		ShadowCasters.setCollecting(true);
		try {
			boolean ownShadow = player != null && player == camera.entity() && !player.isSpectator()
				&& (mode == ShadowCasters.PLAYER || !camera.isDetached());
			if (ownShadow) {
				ShadowCasters.add(this.extractEntity(player, deltaTracker.getGameTimeDeltaPartialTick(!tickRate.isEntityFrozen(player))));
			}
			if (mode != ShadowCasters.ALL) return;

			Frustum shadowVolume = ShaderRenderer.shadowFrustum();
			if (shadowVolume == null) return;
			ShadowCuller culler = ShaderRenderer.shadowCuller();
			double reach = ShaderRenderer.shadowEntityDistance();
			double reachSq = reach * reach;
			Vec3 cameraPos = camera.position();
			EntityRenderDispatcher dispatcher = this.levelRenderer.entityRenderDispatcher();

			for (Entity entity : level.entitiesForRendering()) {
				if (entity instanceof LocalPlayer || this.reshader$inView.contains(entity.getId())) continue;
				if (entity.distanceToSqr(cameraPos) > reachSq) continue;
				// The quick question first: most entities around are nowhere a shadow could reach the view from.
				if (culler != null) {
					// The culler is the last frame's; the allowance covers what the camera turns in one and models larger than their box.
					AABB box = entity.getBoundingBox();
					if (!culler.test(
						(float) (box.minX - cameraPos.x) - CASTER_ALLOWANCE, (float) (box.minY - cameraPos.y) - CASTER_ALLOWANCE, (float) (box.minZ - cameraPos.z) - CASTER_ALLOWANCE,
						(float) (box.maxX - cameraPos.x) + CASTER_ALLOWANCE, (float) (box.maxY - cameraPos.y) + CASTER_ALLOWANCE, (float) (box.maxZ - cameraPos.z) + CASTER_ALLOWANCE
					)) {
						continue;
					}
				}
				float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(!tickRate.isEntityFrozen(entity));
				if (!dispatcher.shouldRender(entity, shadowVolume, cameraPos.x, cameraPos.y, cameraPos.z, partialTicks)) continue;
				ShadowCasters.add(this.extractEntity(entity, partialTicks));
			}
		} finally {
			ShadowCasters.setCollecting(false);
			Profile.end(Profile.EXTRACT_CASTERS, started);
			if (ShadowCasters.DEBUG && (this.reshader$debugTick++ % 200) == 0) {
				StringBuilder sb = new StringBuilder();
				for (Entity entity : level.entitiesForRendering()) {
					sb.append(' ').append(entity.getType().toShortString()).append(this.reshader$inView.contains(entity.getId()) ? "(view)" : "")
						.append('@').append((int) entity.distanceTo(camera.entity()));
				}
				dev.reshader.ReShader.LOGGER.info("Shadow casters: mode {}, {} extra, detached {}, entities:{}", mode, ShadowCasters.count(), camera.isDetached(), sb);
			}
		}
	}

	@Unique
	private int reshader$debugTick;
}
