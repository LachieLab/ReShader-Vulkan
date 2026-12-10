package dev.reshader.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import dev.reshader.ReShader;
import dev.reshader.render.DeviceFeatures;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * With {@code driverExclusiveFullscreen=false}, has the Vulkan instance made with the extension that
 * {@link DeviceFeatures#NO_EXCLUSIVE_FULLSCREEN} builds on. The game's set of extensions to switch on
 * passes through here on its way to the debug set-up, just before the instance is made.
 */
@Mixin(VulkanInstance.class)
public class VulkanInstanceMixin {
	private static final String SURFACE_CAPABILITIES_2 = "VK_KHR_get_surface_capabilities2";

	@ModifyArg(
		method = "<init>",
		at = @At(
			value = "INVOKE",
			target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanDebug;create(IZLjava/util/Set;Ljava/util/Set;)Lcom/mojang/renderpearl/backend/vulkan/VulkanDebug;"
		),
		index = 3
	)
	private Set<String> reshader$addInstanceExtensions(int verbosity, boolean wantsDebugLabels, Set<String> availableExtensions, Set<String> enabledExtensions) {
		if (ReShader.config() != null && !ReShader.config().driverExclusiveFullscreen && availableExtensions.contains(SURFACE_CAPABILITIES_2)) {
			enabledExtensions.add(SURFACE_CAPABILITIES_2);
			DeviceFeatures.surfaceCapabilities2Enabled();
		}
		return enabledExtensions;
	}
}
