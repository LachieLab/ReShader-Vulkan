package dev.reshader.mixin;

import dev.reshader.terrain.SunlessMesh;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Takes what the mesher found out about the light in a section to the mesh made from it. */
@Mixin(SectionCompiler.Results.class)
public class SectionCompilerResultsMixin implements SunlessMesh {
	@Unique
	private boolean reshader$sunless;

	@Override
	public boolean reshader$sunless() {
		return this.reshader$sunless;
	}

	@Override
	public void reshader$setSunless(boolean sunless) {
		this.reshader$sunless = sunless;
	}
}
