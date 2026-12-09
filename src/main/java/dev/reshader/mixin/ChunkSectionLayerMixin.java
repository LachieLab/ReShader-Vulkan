package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkSectionLayer.class)
public class ChunkSectionLayerMixin {
	@ModifyReturnValue(method = "vertexFormat", at = @At("RETURN"))
	private VertexFormat reshader$terrainFormat(VertexFormat original) {
		return TerrainFormat.select(original);
	}
}
