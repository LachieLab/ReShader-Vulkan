package dev.reshader.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The game's count of what it has sent to the graphics card, see {@link dev.reshader.diag.SurfaceWatch}. */
@Mixin(VulkanCommandEncoder.class)
public interface VulkanCommandEncoderAccessor {
	@Accessor("currentSubmitIndex")
	long reshader$currentSubmitIndex();

	@Accessor("submitSemaphore")
	long reshader$submitSemaphore();

	@Invoker("awaitSubmitCompletion")
	boolean reshader$awaitSubmitCompletion(long submitIndex, long timeoutNanos);
}
