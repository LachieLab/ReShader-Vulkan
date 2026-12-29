package dev.reshader.compat.sodium;

import dev.reshader.ReShader;
import dev.reshader.gui.ShaderPackScreen;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * ReShader's part of Sodium's video settings (entry point "sodium:config_api_user"): one page, "General" as Sodium's
 * own first page, with the way to the shader pack screen. No switch for shaders next to it: that screen has one, and
 * Sodium would go on showing the old choice after it was changed there.
 */
public final class SodiumConfigEntry implements ConfigEntryPoint {
	@Override
	public void registerConfigLate(ConfigBuilder builder) {
		builder.registerOwnModOptions()
			.setName("ReShader")
			.setNonTintedIcon(id("icon.png"))
			.addPage(builder.createOptionPage()
				.setName(Component.translatable("options.reshader.sodium.general"))
				.addOption(builder.createExternalButtonOption(id("shader_packs"))
					.setName(Component.translatable("options.reshader.shaderPackSelection"))
					.setTooltip(Component.translatable("options.reshader.sodium.shaderPacks.tooltip"))
					.setScreenConsumer(parent -> Minecraft.getInstance().gui.setScreen(new ShaderPackScreen(parent)))));
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ReShader.MOD_ID, path);
	}
}
