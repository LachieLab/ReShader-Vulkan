package dev.reshader.mixin;

import dev.reshader.diag.SurfaceWatch;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes who asks for the window's swapchain to be rebuilt and how many frames the game starts, see {@link SurfaceWatch}. */
@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "invalidateSurfaceConfiguration", at = @At("HEAD"))
	private void reshader$surfaceInvalidated(CallbackInfo ci) {
		SurfaceWatch.invalidated();
	}

	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void reshader$frameStarted(boolean advanceGameTime, CallbackInfo ci) {
		SurfaceWatch.frameStarted();
	}
}
