package dev.reshader.mixin.sodium;

import com.llamalad7.mixinextras.sugar.Local;
import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fluid is identified as the fluid, also when it shares its block with something else. */
@Mixin(DefaultFluidRenderer.class)
public class DefaultFluidRendererMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void reshader$trackFluid(
		CallbackInfo ci, @Local(argsOnly = true) FluidState fluidState, @Local(argsOnly = true, ordinal = 1) BlockPos offset
	) {
		if (!TerrainFormat.isActive()) return;
		BlockState fluidBlock = fluidState.createLegacyBlock();
		TerrainContext context = TerrainContext.current();
		context.blockId = (short) BlockIds.block(fluidBlock);
		context.renderType = 1;
		if (fluidState.is(FluidTags.WATER)) context.seesSky = true;
		context.emission = (byte) fluidBlock.getLightEmission();
		context.centerX = offset.getX() + 0.5f;
		context.centerY = offset.getY() + 0.5f;
		context.centerZ = offset.getZ() + 0.5f;
	}
}
