package dev.reshader.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.reshader.terrain.SunlessMesh;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A chunk mesh knows whether any light from the sky falls on it. */
@Mixin(CompiledSectionMesh.class)
public class CompiledSectionMeshMixin implements SunlessMesh {
	@Unique
	private boolean reshader$sunless;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void reshader$takeSunless(CallbackInfo ci, @Local(argsOnly = true) SectionCompiler.Results results) {
		this.reshader$sunless = ((SunlessMesh) (Object) results).reshader$sunless();
	}

	@Override
	public boolean reshader$sunless() {
		return this.reshader$sunless;
	}

	@Override
	public void reshader$setSunless(boolean sunless) {
		this.reshader$sunless = sunless;
	}
}
