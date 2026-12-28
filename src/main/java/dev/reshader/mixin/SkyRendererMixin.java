package dev.reshader.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game's sky is a disc above the camera that ends a little over the horizon. Below its rim the game shows the
 * colour the picture was cleared to, which is that of its fog. A pack colours the sky in its own program, which never
 * runs there, and a strip of the wrong colour is left between its sky and the land. While a pack is on, a cone hung
 * from the rim closes the sky below, in the colour of the fog.
 */
@Mixin(SkyRenderer.class)
public class SkyRendererMixin {
	/** The rim of the game's disc. */
	@Unique
	private static final float RIM_RADIUS = 512.0f, RIM_HEIGHT = 16.0f;

	/** The tip and the nine corners around it. */
	@Unique
	private static final int CONE_VERTICES = 10;

	@Unique
	private GpuBuffer reshader$lowerSky;

	@Inject(method = "renderSkyDisc", at = @At("TAIL"))
	private void reshader$closeBelow(RenderPass pass, Vector3fc color, CallbackInfo ci) {
		if (!ShaderRenderer.isRenderingWorld()) return;
		if (this.reshader$lowerSky == null) this.reshader$lowerSky = reshader$buildCone();

		pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.SKY));
		pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms()
			.writeTransform(RenderSystem.getModelViewMatrixCopy(), new Vector4f(ShaderRenderer.fogColor())));
		pass.setVertexBuffer(0, this.reshader$lowerSky.slice());
		pass.draw(CONE_VERTICES, 1, 0, 0);
	}

	@Unique
	private static GpuBuffer reshader$buildCone() {
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(CONE_VERTICES * DefaultVertexFormat.POSITION.getVertexSize())) {
			BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
			builder.addVertex(0.0f, -RIM_RADIUS, 0.0f);
			for (int corner = 0; corner < CONE_VERTICES - 1; corner++) {
				// Around the other way than the disc, because it is seen from above.
				double angle = Math.toRadians(corner * 45.0);
				builder.addVertex((float) (RIM_RADIUS * Math.cos(angle)), RIM_HEIGHT, (float) (-RIM_RADIUS * Math.sin(angle)));
			}
			try (MeshData mesh = builder.buildOrThrow()) {
				return RenderSystem.getDevice().createBuffer(() -> "ReShader sky below the horizon", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
			}
		}
	}

	@Inject(method = "close", at = @At("TAIL"))
	private void reshader$closeCone(CallbackInfo ci) {
		if (this.reshader$lowerSky != null) {
			this.reshader$lowerSky.close();
			this.reshader$lowerSky = null;
		}
	}
}
