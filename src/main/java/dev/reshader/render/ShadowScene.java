package dev.reshader.render;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.joml.Matrix4fc;

import java.util.List;

/**
 * The parts of the level renderer the shadow pass needs: it draws the same chunk meshes and
 * entities as the main pass, selected for the light's view instead of the camera's.
 * Implemented by the level renderer through a mixin.
 */
public interface ShadowScene {
	/**
	 * Collects the chunk sections inside the shadow volume and prepares their draws.
	 *
	 * @param frustum the volume the shadow map covers
	 * @param volume the same volume, for tests in camera-relative coordinates
	 * @param maxDistance sections further than this from the camera along any axis are left out
	 * @param cameraModelView the camera's view rotation, as used for the main terrain pass
	 */
	void reshader$prepareShadowTerrain(Frustum frustum, FrustumIntersection volume, double maxDistance, Matrix4fc cameraModelView);

	void reshader$drawShadowTerrain(RenderPass pass, boolean translucent);

	void reshader$drawShadowFeatures(RenderPass pass, boolean translucent);

	/** The sections the last shadow pass wanted to draw, whether or not their meshes were ready. */
	List<SectionRenderDispatcher.RenderSection> reshader$shadowSections();
}
