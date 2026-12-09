package dev.reshader.render;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.FrustumIntersection;

/**
 * Draws chunk meshes into the shadow map on behalf of a terrain renderer that replaces the
 * game's own (Sodium).
 */
public interface ShadowTerrain {
	/**
	 * Selects the chunk sections inside the shadow volume and prepares their draws. Called
	 * while no render pass is open.
	 *
	 * @param volume      the volume covered by the shadow map, in camera-relative coordinates
	 * @param maxDistance sections further than this from the camera along any axis are left out
	 * @return whether there is anything to draw
	 */
	boolean prepare(LevelRenderer levelRenderer, FrustumIntersection volume, double cameraX, double cameraY, double cameraZ, double maxDistance);

	void draw(RenderPass pass, boolean translucent, GpuSampler sampler);
}
