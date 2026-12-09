package dev.reshader;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ReShader implements ClientModInitializer {
	public static final String MOD_ID = "reshader";
	public static final Logger LOGGER = LoggerFactory.getLogger("ReShader");

	@Override
	public void onInitializeClient() {
		LOGGER.info("ReShader initialising");
	}
}
