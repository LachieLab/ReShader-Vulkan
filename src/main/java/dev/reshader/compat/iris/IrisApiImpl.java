package dev.reshader.compat.iris;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.reshader.ReShader;
import dev.reshader.render.PipelineAssignments;
import dev.reshader.render.ProgramId;
import dev.reshader.render.ShaderRenderer;
import dev.reshader.render.ShadowCasters;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.api.v0.IrisApiConfig;
import net.irisshaders.iris.api.v0.IrisProgram;
import net.irisshaders.iris.api.v0.IrisShadowProgram;
import net.irisshaders.iris.api.v0.IrisShadowRenderCallback;
import net.irisshaders.iris.api.v0.IrisTextVertexSink;

import java.nio.ByteBuffer;
import java.util.function.IntFunction;

/** ReShader's implementation of the Iris-compatible API. */
public final class IrisApiImpl implements IrisApi {
	public static final IrisApiImpl INSTANCE = new IrisApiImpl();

	private static final IrisApiConfig CONFIG = new IrisApiConfig() {
		@Override
		public boolean areShadersEnabled() {
			return ReShader.config() != null && ReShader.config().enabled;
		}

		@Override
		public void setShadersEnabledAndApply(boolean enabled) {
			ReShader.setShadersEnabled(enabled);
		}
	};

	private boolean warnedShadowCallback;

	private IrisApiImpl() {
	}

	@Override
	public int getMinorApiRevision() {
		return 4;
	}

	@Override
	public boolean supportsMultiBackend() {
		return true;
	}

	@Override
	public boolean isShaderPackInUse() {
		return ShaderRenderer.isEnabled();
	}

	@Override
	public boolean isRenderingShadowPass() {
		return ShaderRenderer.isRenderingShadows() || ShadowCasters.collecting();
	}

	@Override
	public Object openMainIrisScreenObj(Object parent) {
		return ReShader.createPackScreen(parent);
	}

	@Override
	public String getMainScreenLanguageKey() {
		return "options.reshader.shaderPackSelection";
	}

	@Override
	public IrisApiConfig getConfig() {
		return CONFIG;
	}

	@Override
	public IrisTextVertexSink createTextVertexSink(int maxQuadCount, IntFunction<ByteBuffer> bufferProvider) {
		return new TextVertexSink(maxQuadCount, bufferProvider);
	}

	@Override
	public float getSunPathRotation() {
		return ShaderRenderer.sunPathRotation();
	}

	@Override
	public void assignPipeline(RenderPipeline pipeline, IrisProgram program) {
		if (program == null) return;
		PipelineAssignments.assign(pipeline, switch (program) {
			case BASIC -> ProgramId.BASIC;
			case TEXTURED -> ProgramId.TEXTURED;
			case TERRAIN -> ProgramId.TERRAIN;
			case TERRAIN_SOLID -> ProgramId.TERRAIN_SOLID;
			case TERRAIN_CUTOUT -> ProgramId.TERRAIN_CUTOUT;
			case TRANSLUCENT -> ProgramId.WATER;
			case SKY_BASIC -> ProgramId.SKY_BASIC;
			case SKY_TEXTURED -> ProgramId.SKY_TEXTURED;
			case ARMOR_GLINT -> ProgramId.ARMOR_GLINT;
			case ENTITIES -> ProgramId.ENTITIES;
			case ENTITIES_TRANSLUCENT -> ProgramId.ENTITIES_TRANSLUCENT;
			case CLOUDS -> ProgramId.CLOUDS;
			case BLOCK -> ProgramId.BLOCK;
			case BLOCK_TRANSLUCENT -> ProgramId.BLOCK_TRANSLUCENT;
			case HAND -> ProgramId.HAND;
			case HAND_TRANSLUCENT -> ProgramId.HAND_WATER;
			case PARTICLES -> ProgramId.PARTICLES;
			case PARTICLES_TRANSLUCENT -> ProgramId.PARTICLES_TRANSLUCENT;
			case EMISSIVE_ENTITIES -> ProgramId.SPIDER_EYES;
			case BEACON_BEAM -> ProgramId.BEACON_BEAM;
			case LINES -> ProgramId.LINE;
		});
	}

	@Override
	public void assignPipelineShadow(RenderPipeline pipeline, IrisShadowProgram program) {
		if (program == null) return;
		PipelineAssignments.assignShadow(pipeline, switch (program) {
			case SHADOW -> ProgramId.SHADOW_SOLID;
			case SHADOW_TERRAIN_CUTOUT -> ProgramId.SHADOW_CUTOUT;
			case SHADOW_TRANSLUCENT -> ProgramId.SHADOW_WATER;
			case SHADOW_ENTITIES -> ProgramId.SHADOW_ENTITIES;
			case SHADOW_LIGHTNING -> ProgramId.SHADOW_LIGHTNING;
			case SHADOW_BLOCK -> ProgramId.SHADOW_BLOCK;
		});
	}

	@Override
	public void registerShadowRenderCallback(IrisShadowRenderCallback callback) {
		// Such callbacks draw straight into the OpenGL framebuffer Iris has bound; there is no equivalent
		// to hand them here, so the geometry they would add simply casts no shadows.
		if (!this.warnedShadowCallback) {
			this.warnedShadowCallback = true;
			ReShader.LOGGER.info("A mod registered a shadow render callback; ReShader does not run those");
		}
	}

	@Override
	public boolean isReverseZDuringShaders() {
		// The world keeps the game's reversed depth; shadow maps use the conventional range.
		return !ShaderRenderer.isRenderingShadows();
	}
}
