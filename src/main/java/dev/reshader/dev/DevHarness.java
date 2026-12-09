package dev.reshader.dev;

import dev.reshader.ReShader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Development aid for automated runs; inactive unless {@code -Dreshader.dev.world=<name>} is
 * given. Opens (creating it if needed) a creative test world right after start-up and then runs
 * the commands listed in {@code -Dreshader.dev.commands} (separated by ';').
 */
public final class DevHarness {
	private static int ticksInWorld;
	private static boolean commandsSent;

	private DevHarness() {
	}

	public static void init() {
		String world = System.getProperty("reshader.dev.world", "");
		if (world.isEmpty()) return;

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> client.execute(() -> open(client, world)));
		ClientTickEvents.END_CLIENT_TICK.register(DevHarness::tick);
	}

	private static void open(Minecraft client, String world) {
		try {
			if (client.getLevelSource().levelExists(world)) {
				client.createWorldOpenFlows().openWorld(world, () -> ReShader.LOGGER.warn("Dev world load cancelled"));
			} else {
				LevelSettings settings = new LevelSettings(world, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
				WorldOptions options = new WorldOptions("reshader".hashCode(), true, false);
				client.createWorldOpenFlows().createFreshLevel(world, settings, options, WorldPresets::createNormalWorldDimensions, new TitleScreen());
			}
		} catch (Exception e) {
			ReShader.LOGGER.error("Could not open dev world", e);
		}
	}

	private static void tick(Minecraft client) {
		if (client.player == null || client.level == null) {
			ticksInWorld = 0;
			return;
		}
		if (++ticksInWorld < 60 || commandsSent) return;
		commandsSent = true;

		for (String command : System.getProperty("reshader.dev.commands", "").split(";")) {
			String c = command.trim();
			if (!c.isEmpty()) client.player.connection.sendCommand(c);
		}
	}
}
