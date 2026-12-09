package dev.reshader.compat.sodium;

import dev.reshader.gui.ShaderPackScreen;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Adds the shader pack screen to Sodium's video settings (entry point "sodium:config_api_user"). */
public final class SodiumConfigEntry implements ConfigEntryPoint {
	@Override
	public void registerConfigLate(ConfigBuilder builder) {
		builder.registerOwnModOptions()
			.setName("ReShader")
			.setNonTintedIcon(Identifier.fromNamespaceAndPath("reshader", "icon.png"))
			.addPage(builder.createExternalPage()
				.setName(Component.translatable("options.reshader.shaderPackSelection"))
				.setScreenConsumer(parent -> Minecraft.getInstance().gui.setScreen(new ShaderPackScreen(parent))));
	}
}
