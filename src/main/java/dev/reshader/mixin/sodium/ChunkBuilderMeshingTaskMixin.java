package dev.reshader.mixin.sodium;

import dev.reshader.compat.sodium.ShadowRegion;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildContext;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderTask;
import net.caffeinemc.mods.sodium.client.util.task.CancellationToken;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Finds out whether any light from the sky falls on the section being meshed, for the shadow map. */
@Mixin(ChunkBuilderMeshingTask.class)
public class ChunkBuilderMeshingTaskMixin {
	private static final String EXECUTE = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
		+ "Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;";

	@Inject(method = EXECUTE, at = @At("HEAD"))
	private void reshader$beginSection(ChunkBuildContext context, CancellationToken token, CallbackInfoReturnable<ChunkBuildOutput> cir) {
		TerrainContext.current().seesSky = false;
	}

	@Inject(method = EXECUTE, at = @At("RETURN"))
	private void reshader$endSection(ChunkBuildContext context, CancellationToken token, CallbackInfoReturnable<ChunkBuildOutput> cir) {
		// Nothing comes back from a task that was called off.
		if (cir.getReturnValue() == null) return;
		RenderSection section = ((ChunkBuilderTask<?>) (Object) this).getRenderSection();
		((ShadowRegion) section.getRegion()).reshader$setSunless(section.getSectionIndex(), TerrainFormat.isActive() && !TerrainContext.current().seesSky);
	}
}
