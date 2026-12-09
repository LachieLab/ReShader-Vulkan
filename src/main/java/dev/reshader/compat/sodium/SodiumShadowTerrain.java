package dev.reshader.compat.sodium;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.reshader.compat.Compat;
import dev.reshader.mixin.sodium.SodiumWorldRendererAccessor;
import dev.reshader.mixin.sodium.SortedRenderListsInvoker;
import dev.reshader.render.ShadowTerrain;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.world.LevelRendererExtension;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import org.joml.FrustumIntersection;

/**
 * Draws Sodium's chunk meshes into the shadow map. The sections are chosen here, for the
 * light's view; turning them into draws is left to Sodium's own renderer, which for the
 * duration is handed the shadow pass's section lists, and separate per-region command batches
 * so the ones it keeps for the camera are left alone.
 */
public final class SodiumShadowTerrain implements ShadowTerrain {
	/** Set while Sodium's renderer is working on the shadow pass rather than the camera's. */
	public static boolean active;

	private static SortedRenderLists activeLists;

	private final ObjectArrayList<ChunkRenderList> lists = new ObjectArrayList<>();
	private final SortedRenderLists sorted = SortedRenderListsInvoker.reshader$create(this.lists);
	private boolean[] cameraDraw = new boolean[0];
	private boolean[] shadowDraw = new boolean[0];
	private int frame;

	private SodiumWorldRenderer renderer;
	private ShadowDrawState drawState;
	private ChunkRenderMatrices matrices;
	private double cameraX;
	private double cameraY;
	private double cameraZ;

	/** The section lists Sodium's renderer should work on instead of the camera's, or null. */
	public static SortedRenderLists activeLists() {
		return active ? activeLists : null;
	}

	@Override
	public boolean prepare(LevelRenderer levelRenderer, FrustumIntersection volume, double cameraX, double cameraY, double cameraZ, double maxDistance) {
		this.renderer = null;
		try {
			return this.prepareLists(levelRenderer, volume, cameraX, cameraY, cameraZ, maxDistance);
		} catch (RuntimeException | LinkageError e) {
			active = false;
			Compat.disableShadowTerrain(e);
			return false;
		}
	}

	private boolean prepareLists(LevelRenderer levelRenderer, FrustumIntersection volume, double cameraX, double cameraY, double cameraZ, double maxDistance) {
		LevelRendererExtension extension = (LevelRendererExtension) levelRenderer;
		SodiumWorldRenderer renderer = extension.sodium$getWorldRenderer();
		ChunkRenderMatrices matrices = extension.sodium$getMatrices();
		if (renderer == null || matrices == null) return false;
		RenderSectionManager manager = ((SodiumWorldRendererAccessor) renderer).reshader$renderSectionManager();
		if (manager == null) return false;

		ObjectArrayList<ChunkRenderList> lists = this.lists;
		lists.clear();
		int frame = ++this.frame;
		float limit = (float) Math.min(maxDistance, 1.0e9);

		for (RenderRegion region : manager.regions.getLoadedRegions()) {
			if (region.getResources() == null) continue;

			float minX = (float) (region.getOriginX() - cameraX);
			float minY = (float) (region.getOriginY() - cameraY);
			float minZ = (float) (region.getOriginZ() - cameraZ);
			float maxX = minX + RenderRegion.REGION_WIDTH * 16.0f;
			float maxY = minY + RenderRegion.REGION_HEIGHT * 16.0f;
			float maxZ = minZ + RenderRegion.REGION_LENGTH * 16.0f;
			if (minX > limit || maxX < -limit || minY > limit || maxY < -limit || minZ > limit || maxZ < -limit) continue;

			int result = volume.intersectAab(minX, minY, minZ, maxX, maxY, maxZ);
			if (result >= 0) continue;
			boolean partly = result != FrustumIntersection.INSIDE
				|| minX < -limit || maxX > limit || minY < -limit || maxY > limit || minZ < -limit || maxZ > limit;

			ShadowRegion shadowRegion = (ShadowRegion) region;
			ChunkRenderList list = shadowRegion.reshader$shadowList();
			list.reset(frame);
			for (int index = 0; index < RenderRegion.REGION_SIZE; index++) {
				if ((region.getSectionFlags(index) & 1) == 0) continue;
				if (partly) {
					// Sections are laid out in their region as x, z, y from the most significant bits down.
					float x = minX + (index >> 5 & 7) * 16.0f;
					float y = minY + (index & 3) * 16.0f;
					float z = minZ + (index >> 2 & 7) * 16.0f;
					if (x > limit || x + 16.0f < -limit || y > limit || y + 16.0f < -limit || z > limit || z + 16.0f < -limit) continue;
					if (!volume.testAab(x, y, z, x + 16.0f, y + 16.0f, z + 16.0f)) continue;
				}
				list.add(index);
			}
			if (list.getSectionsWithGeometryCount() == 0) continue;

			shadowRegion.reshader$clearShadowBatches();
			lists.add(list);
		}
		if (lists.isEmpty()) return false;

		ShadowDrawState drawState = (ShadowDrawState) manager.getChunkRenderer();
		boolean[] draw = drawState.reshader$shouldDraw();
		if (this.cameraDraw.length != draw.length) {
			this.cameraDraw = new boolean[draw.length];
			this.shadowDraw = new boolean[draw.length];
		}

		// The camera's pass has been prepared already; its outcome is put back once the shadow pass has its own.
		System.arraycopy(draw, 0, this.cameraDraw, 0, draw.length);
		activeLists = this.sorted;
		active = true;
		try {
			renderer.prepareChunkRendering(matrices, cameraX, cameraY, cameraZ);
			System.arraycopy(draw, 0, this.shadowDraw, 0, draw.length);
		} finally {
			active = false;
			System.arraycopy(this.cameraDraw, 0, draw, 0, draw.length);
		}

		this.renderer = renderer;
		this.drawState = drawState;
		this.matrices = matrices;
		this.cameraX = cameraX;
		this.cameraY = cameraY;
		this.cameraZ = cameraZ;
		return true;
	}

	@Override
	public void draw(RenderPass pass, boolean translucent, GpuSampler sampler) {
		SodiumWorldRenderer renderer = this.renderer;
		if (renderer == null) return;
		boolean[] draw = this.drawState.reshader$shouldDraw();

		System.arraycopy(draw, 0, this.cameraDraw, 0, draw.length);
		System.arraycopy(this.shadowDraw, 0, draw, 0, draw.length);
		activeLists = this.sorted;
		active = true;
		try {
			renderer.drawChunkLayer(
				pass, translucent ? ChunkSectionLayerGroup.TRANSLUCENT : ChunkSectionLayerGroup.OPAQUE,
				this.matrices, this.cameraX, this.cameraY, this.cameraZ, sampler, null
			);
		} finally {
			active = false;
			System.arraycopy(this.cameraDraw, 0, draw, 0, draw.length);
		}
	}
}
