package dev.reshader.mixin;

import dev.reshader.diag.SurfaceWatch;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes who asks for the window's swapchain to be rebuilt, see {@link SurfaceWatch}. */
@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "invalidateSurfaceConfiguration", at = @At("HEAD"))
	private void reshader$surfaceInvalidated(CallbackInfo ci) {
		SurfaceWatch.invalidated();
	}
}
