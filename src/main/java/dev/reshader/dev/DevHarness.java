package dev.reshader.dev;

import dev.reshader.ReShader;
import dev.reshader.gui.PackOptions;
import dev.reshader.gui.PackOptionsScreen;
import dev.reshader.gui.ShaderPackScreen;
import dev.reshader.render.ShaderRenderer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.nio.file.Path;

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

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (!opened) {
				// Wait for the initial resource load to finish, as a player would have to.
				boolean loading = !client.isGameLoadFinished() || client.gui.overlay() instanceof LoadingOverlay || client.level != null;
				idleTicks = loading ? 0 : idleTicks + 1;
				if (idleTicks == 1 || idleTicks > 0 && idleTicks % 100 == 0) {
					ReShader.LOGGER.info("Dev harness waiting: loaded {}, overlay {}, screen {}", client.isGameLoadFinished(),
						client.gui.overlay() == null ? null : client.gui.overlay().getClass().getName(),
						client.gui.screen() == null ? null : client.gui.screen().getClass().getName());
				}
				if (idleTicks < 40) return;
				// Whatever other mods put in front of the title screen is dismissed, as a player would.
				if (client.gui.overlay() != null) client.gui.setOverlay(null);
				opened = true;
				open(client, world);
				return;
			}
			tick(client);
		});
	}

	private static boolean opened;
	private static int idleTicks;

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
			// Left on purpose: the title screen gets its picture taken too, then the game ends.
			if (left && ++ticksAfter == 200) {
				Screenshot.grab(client.gameDirectory, "dev_title.png", client.gameRenderer.mainRenderTarget(), 1, message -> { });
			} else if (left && ticksAfter == 220) {
				ReShader.LOGGER.info("Dev harness left the world");
				if (Boolean.getBoolean("reshader.dev.exit")) client.stop();
			}
			return;
		}
		ticksInWorld++;
		// -Dreshader.dev.stall=<seconds> holds the thread up once, to see the stall watchdog at work.
		if (ticksInWorld == 50 && Integer.getInteger("reshader.dev.stall", 0) > 0) {
			try {
				Thread.sleep(Integer.getInteger("reshader.dev.stall") * 1000L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		// Nothing may pause the world during a run: not a lost focus, not a screen another mod opens.
		client.options.pauseOnLostFocus = false;
		if (client.gui.screen() != null && !guiView && !(client.gui.screen() instanceof LevelLoadingScreen)) {
			String screen = client.gui.screen().getClass().getName();
			if (!screen.equals(lastClosed)) ReShader.LOGGER.info("Dev harness closing {}", screen);
			lastClosed = screen;
			client.gui.setScreen(null);
		}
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
				ReShader.LOGGER.info("Dev harness done: {}", ShaderRenderer.buildStats());
				if (Boolean.getBoolean("reshader.dev.leave")) {
					// As "Save and Quit to Title" does, which is when some mods draw the world once more.
					left = true;
					client.disconnectFromWorld(Component.empty());
				} else if (Boolean.getBoolean("reshader.dev.exit")) {
					client.stop();
				}
			}
			return;
		}

		String view = views[index].trim();
		// A player that walks: the view bobs, which a standing one never shows.
		if (walking) client.options.keyUp.setDown(true);
		if (view.startsWith("walk:")) {
			if (phase == 0) {
				walking = view.endsWith("on");
				if (!walking) client.options.keyUp.setDown(false);
			}
			return;
		}
		if (view.startsWith("gui:")) {
			// A screen to look at: "gui:packs", "gui:options[:<page>]", "gui:video", "gui:sodium[:<GUI scale>]" or "gui:scale:<n>" (the open one at another GUI scale).
			if (phase == 0) {
				guiView = true;
				openScreen(client, view.substring(4));
				ReShader.LOGGER.info("Dev harness opened {}", view);
			} else if (phase == perView - 1) {
				// Between frames the main target still holds the last one, screen included.
				String name = String.format("dev_%02d_%s.png", index, view.replace(':', '_'));
				Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, message -> { });
			}
			return;
		}
		if (phase == 0) guiView = false;
		if (view.startsWith("cull:")) {
			// Switches the view-dependent shadow culling; no screenshot.
			if (phase == 0) dev.reshader.render.ShadowCuller.viewCulling = view.endsWith("on");
			return;
		}
		if (view.startsWith("stall:")) {
			// Holds the render thread for that many seconds, to try the freeze report; no screenshot.
			if (phase == 0) {
				try {
					Thread.sleep(Long.parseLong(view.substring(6)) * 1000L);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			return;
		}
		if (view.startsWith("fov:")) {
			// Any field of view, as a zoom mod gives; no screenshot.
			if (phase == 0) {
				try {
					java.lang.reflect.Field value = net.minecraft.client.OptionInstance.class.getDeclaredField("value");
					value.setAccessible(true);
					value.set(client.options.fov(), Integer.parseInt(view.substring(4)));
				} catch (ReflectiveOperationException e) {
					ReShader.LOGGER.warn("Dev harness fov", e);
				}
			}
			return;
		}
		if (view.startsWith("pack:")) {
			// Selects another pack, as the shader pack screen would; no screenshot.
			if (phase == 0) ReShader.selectPack(view.substring(5), true);
			return;
		}
		if (view.startsWith("/")) {
			// A command to run at this point of the sequence; no screenshot.
			if (phase == 0) client.player.connection.sendCommand(view.substring(1));
			return;
		}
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
		} else if (phase == Math.max(1, perView - 12)) {
			// Several ticks can pass between two frames; the next view must not begin before this one is drawn.
			pendingShot = String.format("dev_%02d_%s.png", index, view.replace(':', '_'));
		}
	}

	private static String pendingShot;
	private static boolean walking;
	private static String lastClosed;
	private static boolean guiView;

	private static void openScreen(Minecraft client, String what) {
		try {
			if (what.equals("packs")) {
				client.gui.setScreen(new ShaderPackScreen(null));
			} else if (what.startsWith("options")) {
				String dev = System.getProperty("reshader.dev", "");
				Path pack = !dev.isEmpty() ? Path.of(dev) : ReShader.shaderPacksDirectory().resolve(ReShader.config().shaderPack);
				PackOptions options = PackOptions.load(pack, "en_us");
				String page = what.contains(":") ? what.substring(what.indexOf(':') + 1) : null;
				client.gui.setScreen(new PackOptionsScreen(null, options, page, null));
			} else if (what.startsWith("scale:")) {
				// "gui:scale:<n>" changes the GUI scale with whatever screen is open left open, as the video settings do.
				client.options.guiScale().set(Integer.parseInt(what.substring(6)));
				client.resizeGui();
			} else if (what.equals("video")) {
				client.gui.setScreen(new VideoSettingsScreen(null, client, client.options));
			} else if (what.startsWith("sodium")) {
				// "gui:sodium:<n>" shows it at GUI scale n, to fit more of the list of mods.
				if (what.contains(":")) {
					client.options.guiScale().set(Integer.parseInt(what.substring(what.indexOf(':') + 1)));
					client.resizeGui();
				}
				Class<?> screen = Class.forName("net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen");
				client.gui.setScreen((Screen) screen.getMethod("createScreen", Screen.class).invoke(null, (Screen) null));
			}
		} catch (Exception e) {
			ReShader.LOGGER.error("Dev harness could not open {}", what, e);
		}
	}

	/** Called once the world has been drawn and before the HUD and screens are: captures show the world only. */
	public static void afterWorld() {
		String name = pendingShot;
		if (name == null) return;
		pendingShot = null;
		Minecraft client = Minecraft.getInstance();
		Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, message -> { });
		ReShader.LOGGER.info("Dev harness shot {}: {} chunk sections in the shadow map, {}; {}", name, ShaderRenderer.shadowSectionCount(), ShaderRenderer.shadowCuller(), ShaderRenderer.buildStats());
		if (Profile.ON) ReShader.LOGGER.info("Dev harness profile before {}: {}; {}", name, Profile.report(), sodiumState());
	}

	/** What Sodium says about its chunk queues, to tell a slow rebuild from a stale draw. */
	private static String sodiumState() {
		try {
			Class<?> type = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
			Object renderer = type.getMethod("instanceNullable").invoke(null);
			if (renderer == null) return "Sodium is not drawing";
			return "Sodium " + type.getMethod("getDebugStrings", boolean.class).invoke(renderer, true);
		} catch (ReflectiveOperationException | LinkageError e) {
			return "no Sodium";
		}
	}

	private static String[] views;
	private static boolean finished;
	private static boolean left;
	private static int ticksAfter;
}
