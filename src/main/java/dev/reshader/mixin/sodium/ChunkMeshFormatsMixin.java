package dev.reshader.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.reshader.compat.sodium.ExtendedChunkVertex;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Chunk meshes carry the attributes shader packs need while a pack is active. */
@Mixin(ChunkMeshFormats.class)
public class ChunkMeshFormatsMixin {
	@ModifyReturnValue(method = "getCurrent", at = @At("RETURN"))
	private static ChunkVertexType reshader$extend(ChunkVertexType original) {
		return TerrainFormat.isActive() ? ExtendedChunkVertex.of(original) : original;
	}
}
