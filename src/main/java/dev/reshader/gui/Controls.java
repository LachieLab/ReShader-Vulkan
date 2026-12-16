package dev.reshader.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.reshader.ReShader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Key bindings and the entry in the game's own video settings. */
public final class Controls {
	private static KeyMapping reloadKey;
	private static KeyMapping toggleKey;
	private static KeyMapping screenKey;

	private Controls() {
	}

	public static void register() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ReShader.MOD_ID, "shaders"));
		// The same keys Iris uses, so nothing has to be relearned.
		reloadKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reshader.reload", InputConstants.KEY_R, category));
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reshader.toggleShaders", InputConstants.KEY_K, category));
		screenKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reshader.shaderPackSelection", InputConstants.KEY_O, category));

		ClientTickEvents.END_CLIENT_TICK.register(Controls::tick);

		// Without Sodium the game shows its own video settings; put the way in there. (Sodium's
		// screen gets a page of its own through SodiumConfigEntry.)
		// A change of GUI scale can leave the screen's earlier widgets in place; the button is
		// added only once and follows the screen's width, or each change left another behind.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof VideoSettingsScreen)) return;
			Component label = Component.translatable("options.reshader.shaderPackSelection");
			List<AbstractWidget> widgets = Screens.getWidgets(screen);
			widgets.removeIf(widget -> widget instanceof Button && label.equals(widget.getMessage()));
			Button entry = Button.builder(label, button -> client.gui.setScreen(new ShaderPackScreen(screen))).bounds(width - 128, 6, 120, 20).build();
			widgets.add(entry);
			ScreenEvents.beforeTick(screen).register(s -> entry.setX(s.width - 128));
		});
	}

	private static void tick(Minecraft client) {
		while (reloadKey.consumeClick()) {
			ReShader.reloadPack();
			message(client, Component.translatable("reshader.message.reloaded"));
		}
		while (toggleKey.consumeClick()) {
			boolean enable = !ReShader.config().enabled;
			ReShader.setShadersEnabled(enable);
			message(client, Component.translatable(!enable ? "reshader.message.disabled" : ReShader.onVulkan() ? "reshader.message.enabled" : "reshader.message.notVulkan"));
		}
		while (screenKey.consumeClick()) {
			if (client.gui.screen() == null) client.gui.setScreen(new ShaderPackScreen(null));
		}
	}

	private static void message(Minecraft client, Component text) {
		if (client.player != null) client.player.sendOverlayMessage(text);
	}
}
