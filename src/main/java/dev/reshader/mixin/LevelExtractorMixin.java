package dev.reshader.mixin;

import dev.reshader.render.ShaderRenderer;
import dev.reshader.render.ShadowScene;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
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
	public abstract void allChanged();

	/** A change of the chunk vertex format invalidates every mesh and the buffers holding them. */
	@Inject(method = "extract", at = @At("HEAD"))
	private void reshader$applyTerrainFormat(CallbackInfo ci) {
		if (TerrainFormat.applyRequest()) {
			this.levelRenderer.resetLevelRenderData();
			this.allChanged();
		}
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
}
