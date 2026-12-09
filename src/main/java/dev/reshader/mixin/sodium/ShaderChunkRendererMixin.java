package dev.reshader.mixin.sodium;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Sodium builds its terrain pipelines once and keeps them for good. They describe the vertex
 * layout, so they have to be rebuilt whenever chunk meshes change format.
 */
@Mixin(ShaderChunkRenderer.class)
public class ShaderChunkRendererMixin {
	@Shadow
	@Final
	private static Map<TerrainRenderPass, RenderPipeline> programs;

	@Shadow
	@Final
	private static Map<TerrainRenderPass, OitPipelineSet> oitPrograms;

	@Shadow
	@Final
	protected VertexFormat vertexFormat;

	@Unique
	private static VertexFormat reshader$pipelineFormat;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void reshader$dropStalePipelines(ChunkVertexType vertexType, CallbackInfo ci) {
		if (reshader$pipelineFormat != null && reshader$pipelineFormat != this.vertexFormat) {
			programs.clear();
			oitPrograms.clear();
		}
		reshader$pipelineFormat = this.vertexFormat;
	}
}
