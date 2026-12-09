package dev.reshader.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.reshader.ReShader;
import it.unimi.dsi.fastutil.ints.Int2ObjectAVLTreeMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Entities that are drawn into the shadow map only: the player in first person, and entities
 * outside the camera's view whose shadows can still fall into it.
 *
 * <p>They go through the game's own entity rendering together with everything else, but are
 * submitted under orders of their own. That keeps their draws apart, so the main passes can
 * leave them out and the shadow pass can pick them.
 */
public final class ShadowCasters {
	public static final int NONE = 0;
	/** {@code shadowEntities = false} with {@code shadowPlayer = true}: only the player casts a shadow. */
	public static final int PLAYER = 1;
	public static final int ALL = 2;

	/** Far below any order the game or another mod submits under. */
	private static final int ORDER_BASE = -0x40000000;

	private static final List<EntityRenderState> STATES = new ArrayList<>();
	private static final Set<FeatureRenderPhase<?>> PHASES = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final SubmitNodeStorage SCRATCH = new SubmitNodeStorage();

	private static int mode;
	private static boolean collecting;
	private static boolean broken;

	public static final boolean DEBUG = Boolean.getBoolean("reshader.debug.shadowCasters");

	private ShadowCasters() {
	}

	public static int count() {
		return STATES.size();
	}

	/** Starts a frame's entity extraction. */
	public static void begin(int newMode) {
		STATES.clear();
		mode = broken ? NONE : newMode;
	}

	public static int mode() {
		return mode;
	}

	public static void add(EntityRenderState state) {
		STATES.add(state);
	}

	/** Whether shadow-only entities are being extracted or submitted right now. */
	public static boolean collecting() {
		return collecting;
	}

	public static void setCollecting(boolean value) {
		collecting = value;
	}

	/** Submits the frame's shadow-only entities into the storage the main frame is prepared from. */
	public static void submit(EntityRenderDispatcher dispatcher, LevelRenderState level, SubmitNodeStorage storage, boolean improvedTransparency) {
		PHASES.clear();
		if (STATES.isEmpty()) return;

		Int2ObjectAVLTreeMap<SubmitNodeCollection> scratch = SCRATCH.getSubmitsPerOrder();
		collecting = true;
		try {
			SCRATCH.setUseImprovedTransparency(improvedTransparency);
			PoseStack poseStack = new PoseStack();
			Vec3 camera = level.cameraRenderState.pos;
			for (EntityRenderState state : STATES) {
				dispatcher.submit(state, level.cameraRenderState, state.x - camera.x, state.y - camera.y, state.z - camera.z, poseStack, SCRATCH);
			}

			Int2ObjectAVLTreeMap<SubmitNodeCollection> target = storage.getSubmitsPerOrder();
			for (Int2ObjectMap.Entry<SubmitNodeCollection> entry : scratch.int2ObjectEntrySet()) {
				SubmitNodeCollection collection = entry.getValue();
				// Glow outlines belong to what the camera sees.
				collection.outline.clear();
				target.put(ORDER_BASE + entry.getIntKey(), collection);
				PHASES.addAll(collection.allPhases());
			}
		} catch (RuntimeException e) {
			broken = true;
			mode = NONE;
			PHASES.clear();
			ReShader.LOGGER.warn("Entities outside the view no longer cast shadows: submitting them failed", e);
		} finally {
			collecting = false;
			STATES.clear();
			scratch.clear();
			// Name tags seen through walls are not shadow casters.
			SCRATCH.seeThrough().sortInto((submit, strictlyOrdered) -> { });
		}
	}

	/** Whether a phase of the prepared frame is left out of the pass being drawn. */
	public static boolean skips(FeatureRenderPhase<?> phase) {
		boolean shadowOnly = !PHASES.isEmpty() && PHASES.contains(phase);
		if (ShaderRenderer.isRenderingShadows()) return mode == PLAYER && !shadowOnly;
		return shadowOnly;
	}
}
