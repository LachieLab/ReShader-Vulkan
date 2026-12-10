package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import dev.reshader.diag.SurfaceWatch;
import dev.reshader.render.DeviceFeatures;
import it.unimi.dsi.fastutil.longs.LongList;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTFullScreenExclusive;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkSurfaceFullScreenExclusiveInfoEXT;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records what happens to the window's surface, and gives the wait before a swapchain is replaced a time
 * limit, see {@link SurfaceWatch}.
 */
@Mixin(VulkanGpuSurface.class)
public class VulkanGpuSurfaceMixin {
	@Shadow
	@Final
	private VulkanDevice device;

	@Shadow
	private long swapchain;

	@Shadow
	private int swapchainWidth;

	@Shadow
	private int swapchainHeight;

	@Shadow
	@Final
	private LongList swapchainImages;

	@Shadow
	private int currentImageIndex;

	/** Set while the game replaces a swapchain, as opposed to closing the surface for good. */
	@Unique
	private boolean reshader$rebuilding;

	/** Whether the wait before the current replacement was the one with a time limit. */
	@Unique
	private boolean reshader$waitReplaced;

	@Inject(method = "configure", at = @At("HEAD"))
	private void reshader$configuring(GpuSurface.Configuration config, CallbackInfo ci) {
		this.reshader$rebuilding = this.swapchain != 0L;
		SurfaceWatch.configuring(this.device, config.width(), config.height(), config.presentMode(), this.swapchain != 0L, this.swapchainWidth, this.swapchainHeight);
	}

	@Inject(method = "configure", at = @At("RETURN"))
	private void reshader$configured(GpuSurface.Configuration config, CallbackInfo ci) {
		SurfaceWatch.configured(this.swapchainImages.size());
	}

	/** With {@code driverExclusiveFullscreen=false}: the new swapchain says that the driver is to leave the screen to the desktop. */
	@ModifyArg(
		method = "configure",
		at = @At(
			value = "INVOKE",
			target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkCreateSwapchainKHR(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"
		),
		index = 1
	)
	private VkSwapchainCreateInfoKHR reshader$noDriverFullscreen(VkSwapchainCreateInfoKHR info) {
		if (DeviceFeatures.noExclusiveFullscreen()) {
			// On the game's own stack frame, which outlives the call this goes into.
			VkSurfaceFullScreenExclusiveInfoEXT exclusive = VkSurfaceFullScreenExclusiveInfoEXT.calloc(MemoryStack.stackGet())
				.sType$Default()
				.fullScreenExclusive(EXTFullScreenExclusive.VK_FULL_SCREEN_EXCLUSIVE_DISALLOWED_EXT);
			exclusive.pNext(info.pNext());
			info.pNext(exclusive.address());
			SurfaceWatch.noDriverFullscreen();
		}
		return info;
	}

	@Inject(method = "acquireNextTexture", at = @At("RETURN"))
	private void reshader$imageAcquired(CallbackInfo ci) {
		SurfaceWatch.image(this.currentImageIndex);
	}

	@WrapOperation(
		method = "destroySwapchain",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanQueue;waitIdle()V")
	)
	private void reshader$waitWithLimit(VulkanQueue queue, Operation<Void> original) {
		boolean rebuilding = this.reshader$rebuilding;
		this.reshader$rebuilding = false;
		this.reshader$waitReplaced = rebuilding && SurfaceWatch.awaitSentFrames(this.device);
		if (!this.reshader$waitReplaced) original.call(queue);
	}

	/**
	 * The last image shown may still be waiting for its semaphore when the frames before it are finished.
	 * Without the wait for the whole queue, these semaphores are handed to the game's own queue of things to
	 * destroy once later frames are through.
	 */
	@WrapOperation(
		method = "destroySwapchain",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VK12;vkDestroySemaphore(Lorg/lwjgl/vulkan/VkDevice;JLorg/lwjgl/vulkan/VkAllocationCallbacks;)V")
	)
	private void reshader$destroyLater(VkDevice vkDevice, long semaphore, VkAllocationCallbacks allocator, Operation<Void> original) {
		if (this.reshader$waitReplaced) {
			this.device.createCommandEncoder().queueForDestroy(() -> VK12.vkDestroySemaphore(vkDevice, semaphore, null));
		} else {
			original.call(vkDevice, semaphore, allocator);
		}
	}

	@ModifyExpressionValue(
		method = "acquireNextTexture",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkAcquireNextImageKHR(Lorg/lwjgl/vulkan/VkDevice;JJJJLjava/nio/IntBuffer;)I")
	)
	private int reshader$acquired(int result) {
		return SurfaceWatch.acquired(result);
	}

	@ModifyExpressionValue(
		method = "present",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkQueuePresentKHR(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkPresentInfoKHR;)I")
	)
	private int reshader$presented(int result) {
		return SurfaceWatch.presentedWith(result);
	}
}
