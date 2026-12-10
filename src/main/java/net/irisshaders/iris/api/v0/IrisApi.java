package net.irisshaders.iris.api.v0;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.reshader.compat.iris.IrisApiImpl;

import java.nio.ByteBuffer;
import java.util.function.IntFunction;

/**
 * The public API other mods use to cooperate with a shader pack loader, under the names the Iris
 * project established for it. ReShader implements it so that mods written against that API keep
 * working; nothing else of Iris exists here.
 */
public interface IrisApi {
	static IrisApi getInstance() {
		return IrisApiImpl.INSTANCE;
	}

	int getMinorApiRevision();

	/** Whether shader packs run on graphics backends other than OpenGL. */
	boolean supportsMultiBackend();

	/** Whether world rendering currently goes through a shader pack. */
	boolean isShaderPackInUse();

	/** Whether the geometry being drawn right now goes into the shadow map. */
	boolean isRenderingShadowPass();

	/** @return the shader pack screen (a {@code Screen}); {@code parent} is the screen to return to */
	Object openMainIrisScreenObj(Object parent);

	String getMainScreenLanguageKey();

	IrisApiConfig getConfig();

	IrisTextVertexSink createTextVertexSink(int maxQuadCount, IntFunction<ByteBuffer> bufferProvider);

	float getSunPathRotation();

	/** Declares which kind of geometry a custom pipeline draws, so the matching pack program is used for it. */
	void assignPipeline(RenderPipeline pipeline, IrisProgram program);

	void assignPipelineShadow(RenderPipeline pipeline, IrisShadowProgram program);

	void registerShadowRenderCallback(IrisShadowRenderCallback callback);

	boolean isReverseZDuringShaders();
}
