package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import dev.reshader.ReShader;
import dev.reshader.render.DeviceFeatures;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Has the Vulkan device created with the features shader packs cannot do without. */
@Mixin(VulkanFeatureSets.class)
public class VulkanFeatureSetsMixin {
	@ModifyReturnValue(method = "optionalFeatureSets", at = @At("RETURN"))
	private static Set<FeatureSet> reshader$addFeatures(Set<FeatureSet> original) {
		Set<FeatureSet> sets = new ObjectOpenHashSet<>(original);
		sets.add(DeviceFeatures.INDEPENDENT_BLEND);
		if (ReShader.config() != null && !ReShader.config().driverExclusiveFullscreen) sets.add(DeviceFeatures.NO_EXCLUSIVE_FULLSCREEN);
		return sets;
	}
}
