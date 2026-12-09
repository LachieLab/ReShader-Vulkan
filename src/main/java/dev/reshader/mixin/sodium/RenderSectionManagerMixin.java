package dev.reshader.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.reshader.compat.sodium.SodiumShadowTerrain;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** While the shadow pass is being drawn, the renderer works on the sections the light sees. */
@Mixin(RenderSectionManager.class)
public class RenderSectionManagerMixin {
	@ModifyReturnValue(method = "getRenderLists", at = @At("RETURN"))
	private SortedRenderLists reshader$shadowLists(SortedRenderLists original) {
		SortedRenderLists shadow = SodiumShadowTerrain.activeLists();
		return shadow != null ? shadow : original;
	}
}
