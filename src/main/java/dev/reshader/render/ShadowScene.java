package dev.reshader.render;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4fc;

import java.util.List;

/**
 * The parts of the level renderer the shadow pass needs: it draws the same chunk meshes and
 * entities as the main pass, selected for the light's view instead of the camera's.
 * Implemented by the level renderer through a mixin.
 */
public interface ShadowScene {
	/**
	 * Collects the chunk sections worth drawing into the shadow map and prepares their draws.
	 *
	 * @param frustum the volume the shadow map covers
	 * @param culler tells which boxes, in camera-relative coordinates, are worth drawing
	 * @param cameraModelView the camera's view rotation, as used for the main terrain pass
	 * @param sunless whether sections no light from the sky falls on are drawn as well
	 */
	void reshader$prepareShadowTerrain(Frustum frustum, ShadowCuller culler, Matrix4fc cameraModelView, boolean sunless);

	void reshader$drawShadowTerrain(RenderPass pass, boolean translucent);

	void reshader$drawShadowFeatures(RenderPass pass, boolean translucent);

	/** How many chunk sections the last shadow pass selected. */
	int reshader$shadowSectionCount();

	/** The sections the last shadow pass wanted to draw, whether or not their meshes were ready. */
	List<SectionRenderDispatcher.RenderSection> reshader$shadowSections();
}
