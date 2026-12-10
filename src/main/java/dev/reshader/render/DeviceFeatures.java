package dev.reshader.render;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkPhysicalDevice;

/** What ReShader asks of the graphics device beyond what the game does. */
public final class DeviceFeatures {
	private static volatile boolean independentBlend;
	private static volatile VkPhysicalDevice physicalDevice;
	private static final Map<GpuFormat, Boolean> BLENDABLE = new ConcurrentHashMap<>();

	/**
	 * A blend state and write mask per colour attachment. Every program of a pack draws to several buffers at
	 * once and blends or masks each in its own way; a device hands that out only when asked to at creation.
	 */
	public static final FeatureSet INDEPENDENT_BLEND = new FeatureSet(
		"ReShader independent blending",
		Set.of(),
		Set.of(new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "independentBlend")),
		// Asked only of the device the game goes on to use, and only once it is known to have the feature.
		device -> {
			independentBlend = true;
			physicalDevice = device;
			return true;
		}
	);

	private DeviceFeatures() {
	}

	/**
	 * Whether the device can blend into a colour buffer of that format. Which formats it can differs between
	 * graphics cards, signed ones above all, and a pipeline that blends into one that cannot is not valid.
	 */
	public static boolean blendable(GpuFormat format) {
		if (TargetSettings.isInteger(format)) return false;
		VkPhysicalDevice device = physicalDevice;
		if (device == null) return true;
		return BLENDABLE.computeIfAbsent(format, f -> {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				VkFormatProperties properties = VkFormatProperties.calloc(stack);
				VK10.vkGetPhysicalDeviceFormatProperties(device, VulkanConst.toVk(f), properties);
				return (properties.optimalTilingFeatures() & VK10.VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT) != 0;
			} catch (RuntimeException e) {
				return true;
			}
		});
	}

	/** Whether colour attachments may differ in how they are blended and masked. */
	public static boolean independentBlend() {
		return independentBlend;
	}
}
