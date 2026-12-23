package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.reshader.terrain.BlockIds;
import dev.reshader.terrain.SunlessMesh;
import dev.reshader.terrain.TerrainBuilderExt;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells the mesh builders which block they are receiving geometry for. */
@Mixin(SectionCompiler.class)
public class SectionCompilerMixin {
	@ModifyExpressionValue(method = "getOrBeginLayer", at = @At(value = "NEW", target = "com/mojang/blaze3d/vertex/BufferBuilder"))
	private BufferBuilder reshader$attachContext(BufferBuilder builder) {
		((TerrainBuilderExt) builder).reshader$setContext(TerrainContext.current());
		return builder;
	}

	@ModifyExpressionValue(
		method = "compile",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
	)
	private BlockState reshader$trackBlock(BlockState state, @Local(ordinal = 2) BlockPos pos, @Local(argsOnly = true) RenderSectionRegion region) {
		if (TerrainFormat.isActive() && !state.isAir()) {
			TerrainContext context = TerrainContext.current();
			context.blockId = (short) BlockIds.block(state);
			context.renderType = 0;
			context.emission = (byte) state.getLightEmission();
			context.centerX = SectionPos.sectionRelative(pos.getX()) + 0.5f;
			context.centerY = SectionPos.sectionRelative(pos.getY()) + 0.5f;
			context.centerZ = SectionPos.sectionRelative(pos.getZ()) + 0.5f;
			// The bed of deep water is dark, but nothing else keeps the sun from what is below it. Where the water is in
			// this section, trackFluid sees it; here it is the section above that is looked into.
			if (!context.seesSky && SectionPos.sectionRelative(pos.getY()) == 15 && region.getFluidState(pos.above()).is(FluidTags.WATER)) context.seesSky = true;
		}
		return state;
	}

	@Inject(method = "compile", at = @At("HEAD"))
	private void reshader$beginSection(CallbackInfoReturnable<SectionCompiler.Results> cir) {
		TerrainContext.current().seesSky = false;
	}

	@Inject(method = "compile", at = @At("RETURN"))
	private void reshader$endSection(CallbackInfoReturnable<SectionCompiler.Results> cir) {
		// Only the extended format's quads are looked at.
		((SunlessMesh) (Object) cir.getReturnValue()).reshader$setSunless(TerrainFormat.isActive() && !TerrainContext.current().seesSky);
	}

	@WrapOperation(
		method = "compile",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/FluidRenderer;tesselate(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V")
	)
	private void reshader$trackFluid(
		FluidRenderer renderer, BlockAndTintGetter level, BlockPos pos, FluidRenderer.Output output, BlockState blockState, FluidState fluidState, Operation<Void> original
	) {
		if (!TerrainFormat.isActive()) {
			original.call(renderer, level, pos, output, blockState, fluidState);
			return;
		}

		// A waterlogged block's fluid is identified as the fluid, not as the block containing it.
		TerrainContext context = TerrainContext.current();
		short blockId = context.blockId;
		byte emission = context.emission;
		BlockState fluidBlock = fluidState.createLegacyBlock();
		if (fluidState.is(FluidTags.WATER)) context.seesSky = true;
		context.blockId = (short) BlockIds.block(fluidBlock);
		context.renderType = 1;
		context.emission = (byte) fluidBlock.getLightEmission();
		try {
			original.call(renderer, level, pos, output, blockState, fluidState);
		} finally {
			context.blockId = blockId;
			context.renderType = 0;
			context.emission = emission;
		}
	}
}
