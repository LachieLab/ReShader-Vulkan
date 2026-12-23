package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.reshader.dev.Profile;
import dev.reshader.compat.Compat;
import dev.reshader.render.ShaderRenderer;
import dev.reshader.render.ShadowCasters;
import dev.reshader.render.ShadowCuller;
import dev.reshader.render.ShadowScene;
import dev.reshader.render.ShadowTerrain;
import dev.reshader.terrain.SunlessMesh;
import dev.reshader.terrain.TerrainFormat;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin implements ShadowScene {
	@Shadow
	@Final
	private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

	@Shadow
	@Final
	private SectionOcclusionGraph sectionOcclusionGraph;

	@Shadow
	@Final
	private TextureManager textureManager;

	@Shadow
	private ViewArea viewArea;

	@Shadow
	@Final
	private EntityRenderDispatcher entityRenderDispatcher;

	@Shadow
	@Final
	private SubmitNodeStorage submitNodeStorage;

	@Shadow
	@Final
	private GameRenderer gameRenderer;

	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Shadow
	private GpuSampler chunkLayerSampler;

	@Shadow
	private boolean usingMultiDrawIndirectForTerrain;

	@Shadow
	public abstract ChunkSectionsToRender prepareChunkRenders(Matrix4fc modelViewMatrix, boolean respectTranslucentOrder);

	@Shadow
	public abstract ChunkSectionsToRender prepareChunkRendersIndirect(Matrix4fc modelViewMatrix, boolean respectTranslucentOrder);

	@Unique
	private final ObjectArrayList<SectionRenderDispatcher.RenderSection> reshader$shadowSections = new ObjectArrayList<>();

	@Unique
	private final ObjectArrayList<SectionRenderDispatcher.RenderSection> reshader$savedSections = new ObjectArrayList<>();

	@Unique
	private final ObjectArrayList<SectionRenderDispatcher.RenderSection> reshader$drawnShadowSections = new ObjectArrayList<>();

	@Unique
	private int reshader$drawnShadowSectionCount;

	@Unique
	private ViewArea reshader$shadowViewArea;

	@Unique
	private ChunkSectionsToRender reshader$shadowTerrain;

	@Unique
	private ShadowTerrain reshader$externalTerrain;

	@Unique
	private FeatureRenderDispatcher.PreparedFrame reshader$featureFrame;

	/** Splits the main pass so deferred programs can run between opaque and translucent geometry. */
	@ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
	private RenderPass reshader$beginTranslucent(RenderPass renderPass) {
		return ShaderRenderer.beginTranslucent(renderPass);
	}

	@ModifyExpressionValue(
		method = "extractSectionDrawGroups",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;getVertexFormatBinding(I)Lcom/mojang/renderpearl/api/vertex/VertexFormat;")
	)
	private VertexFormat reshader$terrainFormat(VertexFormat original) {
		return TerrainFormat.select(original);
	}

	@Inject(method = "executeClassicTransparency", at = @At("RETURN"))
	private void reshader$endTranslucent(CallbackInfo ci, @Local(argsOnly = true) RenderPass renderPass) {
		ShaderRenderer.endTranslucent(renderPass);
	}

	// ------------------------------------------------------------------------------------------
	// Shadow pass
	// ------------------------------------------------------------------------------------------

	@Inject(method = "addMainPass", at = @At("HEAD"))
	private void reshader$captureFeatures(CallbackInfo ci, @Local(argsOnly = true) FeatureRenderDispatcher.PreparedFrame featureFrame) {
		this.reshader$featureFrame = featureFrame;
	}

	/** Shadow-only entities are prepared with the rest of the frame's features. */
	@Inject(method = "submitFeatures", at = @At("TAIL"))
	private void reshader$submitShadowCasters(CallbackInfo ci, @Local(argsOnly = true) LevelRenderState levelRenderState) {
		long started = Profile.start();
		ShadowCasters.submit(this.entityRenderDispatcher, levelRenderState, this.submitNodeStorage, this.gameRenderer.useImprovedTransparency());
		Profile.end(Profile.SUBMIT_CASTERS, started);
	}

	/** The last step before the main pass is opened; nothing is being drawn at this point. */
	@Inject(method = "prepareTranslucents", at = @At("RETURN"))
	private void reshader$renderShadows(CallbackInfo ci) {
		try {
			ShaderRenderer.renderShadows(this);
		} finally {
			this.reshader$featureFrame = null;
			this.reshader$shadowTerrain = null;
			this.reshader$externalTerrain = null;
		}
	}

	@Override
	public void reshader$prepareShadowTerrain(Frustum frustum, ShadowCuller culler, Matrix4fc cameraModelView, boolean sunless) {
		ObjectArrayList<SectionRenderDispatcher.RenderSection> sections = this.reshader$shadowSections;
		sections.clear();
		this.reshader$drawnShadowSectionCount = 0;
		this.reshader$shadowTerrain = null;
		this.reshader$externalTerrain = null;
		this.reshader$shadowViewArea = this.viewArea;
		if (this.viewArea == null) return;

		// Another mod's terrain renderer knows its own meshes; the game's sections are empty stand-ins then.
		if (Compat.replacesTerrain()) {
			ShadowTerrain external = Compat.shadowTerrain();
			Vec3 camera = this.levelRenderState.cameraRenderState.pos;
			if (external != null && external.prepare((LevelRenderer) (Object) this, culler, sunless, camera.x, camera.y, camera.z)) {
				this.reshader$externalTerrain = external;
			}
			return;
		}

		final double x = frustum.getCamX();
		final double y = frustum.getCamY();
		final double z = frustum.getCamZ();
		this.sectionOcclusionGraph.getOctree().visitNodes((node, fullyVisible, depth, close) -> {
			SectionRenderDispatcher.RenderSection section = node.getSection();
			if (section == null) return;
			AABB box = section.getBoundingBox();
			if (!culler.test(
				(float) (box.minX - x), (float) (box.minY - y), (float) (box.minZ - z),
				(float) (box.maxX - x), (float) (box.maxY - y), (float) (box.maxZ - z)
			)) {
				return;
			}
			sections.add(section);
		}, frustum, 0);
		if (sections.isEmpty()) return;

		// What is not drawn stays in the list: that is what keeps its mesh up to date, and with it what is known of its light.
		ObjectArrayList<SectionRenderDispatcher.RenderSection> drawn = this.reshader$drawnShadowSections;
		drawn.clear();
		for (int i = 0, n = sections.size(); i < n; i++) {
			SectionRenderDispatcher.RenderSection section = sections.get(i);
			SectionMesh mesh = section.getSectionMesh();
			if (!mesh.hasRenderableLayers() || !sunless && mesh instanceof SunlessMesh light && light.reshader$sunless()) continue;
			drawn.add(section);
		}
		this.reshader$drawnShadowSectionCount = drawn.size();
		if (drawn.isEmpty()) return;

		// The game turns its list of visible sections into draws; it does the same for the shadow casters here.
		ObjectArrayList<SectionRenderDispatcher.RenderSection> visible = this.visibleSections;
		ObjectArrayList<SectionRenderDispatcher.RenderSection> saved = this.reshader$savedSections;
		saved.clear();
		saved.addAll(visible);
		visible.clear();
		visible.addAll(drawn);
		try {
			this.reshader$shadowTerrain = this.usingMultiDrawIndirectForTerrain
				? this.prepareChunkRendersIndirect(cameraModelView, false)
				: this.prepareChunkRenders(cameraModelView, false);
		} finally {
			visible.clear();
			visible.addAll(saved);
			saved.clear();
			drawn.clear();
		}
	}

	@Override
	public void reshader$drawShadowTerrain(RenderPass pass, boolean translucent) {
		ShadowTerrain external = this.reshader$externalTerrain;
		if (external != null) {
			if (this.chunkLayerSampler != null) external.draw(pass, translucent, this.chunkLayerSampler);
			return;
		}

		ChunkSectionsToRender terrain = this.reshader$shadowTerrain;
		if (terrain == null || this.chunkLayerSampler == null) return;
		GpuTextureView atlas = this.textureManager.getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
		terrain.renderGroup(translucent ? ChunkSectionLayerGroup.TRANSLUCENT : ChunkSectionLayerGroup.OPAQUE, pass, this.chunkLayerSampler, atlas, false);
	}

	@Override
	public void reshader$drawShadowFeatures(RenderPass pass, boolean translucent) {
		FeatureRenderDispatcher.PreparedFrame frame = this.reshader$featureFrame;
		if (frame == null) return;
		if (translucent) {
			frame.executeTranslucent(pass);
			frame.executeTranslucentAfterTerrain(pass);
		} else {
			frame.executeSolid(pass);
		}
	}

	@Override
	public int reshader$shadowSectionCount() {
		ShadowTerrain external = this.reshader$externalTerrain;
		return external != null ? external.sectionCount() : this.reshader$drawnShadowSectionCount;
	}

	@Override
	public List<SectionRenderDispatcher.RenderSection> reshader$shadowSections() {
		// Sections belong to the view area they were created for.
		return this.viewArea != null && this.viewArea == this.reshader$shadowViewArea ? this.reshader$shadowSections : List.of();
	}
}
