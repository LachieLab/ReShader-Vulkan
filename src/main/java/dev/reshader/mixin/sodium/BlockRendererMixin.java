package dev.reshader.mixin.sodium;

import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the vertex encoder which block it is receiving geometry for. */
@Mixin(BlockRenderer.class)
public class BlockRendererMixin {
	@Inject(method = "renderModel", at = @At("HEAD"))
	private void reshader$trackBlock(BlockStateModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
		if (!TerrainFormat.isActive()) return;
		TerrainContext context = TerrainContext.current();
		context.blockId = (short) BlockIds.block(state);
		context.renderType = 0;
		context.emission = (byte) state.getLightEmission();
		context.centerX = origin.getX() + 0.5f;
		context.centerY = origin.getY() + 0.5f;
		context.centerZ = origin.getZ() + 0.5f;
	}
}
