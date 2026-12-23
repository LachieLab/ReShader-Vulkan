package dev.reshader.mixin.sodium;

import com.llamalad7.mixinextras.sugar.Local;
import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the vertex encoder which block it is receiving geometry for. */
@Mixin(BlockRenderer.class)
public class BlockRendererMixin {
	@Unique
	private LevelSlice reshader$slice;

	@Inject(method = "prepare", at = @At("HEAD"))
	private void reshader$takeSlice(CallbackInfo ci, @Local(argsOnly = true) LevelSlice slice) {
		this.reshader$slice = slice;
	}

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
		// Water in the section above, see SectionCompilerMixin.
		if (!context.seesSky && (pos.getY() & 15) == 15 && this.reshader$slice.getFluidState(pos.above()).is(FluidTags.WATER)) context.seesSky = true;
	}
}
