package dev.reshader.dev;

import dev.reshader.ReShader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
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
		ticksInWorld++;
		if (ticksInWorld < 60) return;

		if (!commandsSent) {
			commandsSent = true;
			for (String command : System.getProperty("reshader.dev.commands", "").split(";")) {
				String c = command.trim();
				if (!c.isEmpty()) client.player.connection.sendCommand(c);
			}
			String list = System.getProperty("reshader.dev.views", "");
			views = list.isEmpty() ? new String[0] : list.split(";");
			return;
		}

		// Views are "<stop after program>:<colour target>[:<rsDebug value>]", "final", "off" or "on"; one screenshot is taken of each.
		int settle = Integer.getInteger("reshader.dev.settle", 100);
		int perView = Integer.getInteger("reshader.dev.viewTicks", 12);
		int t = ticksInWorld - 60 - settle;
		if (t < 0 || views == null || views.length == 0) return;

		int index = t / perView;
		int phase = t % perView;
		if (index >= views.length) {
			if (!finished) {
				finished = true;
				ShaderRenderer.debugStopAfter = "";
				ShaderRenderer.debugShowTarget = -1;
				if (Boolean.getBoolean("reshader.dev.exit")) client.stop();
			}
			return;
		}

		String view = views[index].trim();
		if (phase == 0 && view.equals("off")) {
			// "off" and "on" switch the pack off and back on; the screenshot shows the result.
			ShaderRenderer.setPack(null);
		} else if (phase == 0 && view.equals("on")) {
			ReShader.reloadPack();
		} else if (phase == 0) {
			String[] parts = view.split(":");
			ShaderRenderer.debugStopAfter = parts.length >= 2 ? parts[0] : "";
			ShaderRenderer.debugShowTarget = parts.length >= 2 ? Integer.parseInt(parts[1]) : -1;
			ShaderRenderer.debugValue = parts.length >= 3 ? Integer.parseInt(parts[2]) : 0;
		} else if (phase == perView - 1) {
			String name = String.format("dev_%02d_%s.png", index, view.replace(':', '_'));
			Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, message -> { });
		}
	}

	private static String[] views;
	private static boolean finished;
}
