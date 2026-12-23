package dev.reshader.render;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.renderer.LevelRenderer;

/**
 * Draws chunk meshes into the shadow map on behalf of a terrain renderer that replaces the
 * game's own (Sodium).
 */
public interface ShadowTerrain {
	/**
	 * Selects the chunk sections worth drawing into the shadow map and prepares their draws.
	 * Called while no render pass is open.
	 *
	 * @param culler tells which boxes, in camera-relative coordinates, are worth drawing
	 * @param sunless whether sections no light from the sky falls on are drawn as well
	 * @return whether there is anything to draw
	 */
	boolean prepare(LevelRenderer levelRenderer, ShadowCuller culler, boolean sunless, double cameraX, double cameraY, double cameraZ);

	/** How many chunk sections the last {@link #prepare} selected. */
	int sectionCount();

	void draw(RenderPass pass, boolean translucent, GpuSampler sampler);
}
