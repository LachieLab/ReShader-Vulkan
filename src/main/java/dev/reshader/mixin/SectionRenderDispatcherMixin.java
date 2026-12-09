package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Chunk vertex buffers are sub-allocated in units of the vertex size. */
@Mixin(SectionRenderDispatcher.class)
public class SectionRenderDispatcherMixin {
	@ModifyExpressionValue(
		method = "lambda$new$0",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;getVertexFormatBinding(I)Lcom/mojang/renderpearl/api/vertex/VertexFormat;")
	)
	private VertexFormat reshader$terrainFormat(VertexFormat original) {
		return TerrainFormat.select(original);
	}
}
