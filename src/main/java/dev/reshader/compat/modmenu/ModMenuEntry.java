package dev.reshader.compat.modmenu;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.reshader.gui.ShaderPackScreen;

/** Makes Mod Menu's settings button open the shader pack screen (entry point "modmenu"). */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return ShaderPackScreen::new;
	}
}
