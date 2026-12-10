package dev.reshader.diag;

import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.reshader.ReShader;
import dev.reshader.mixin.VulkanCommandEncoderAccessor;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;

/**
 * Keeps track of what happens to the window's Vulkan surface, and keeps the game from waiting without end
 * when it rebuilds it.
 *
 * <p>Before the game replaces its swapchain (after a resize, a switch to or from fullscreen, or when the
 * driver says the old one no longer fits) it calls {@code vkQueueWaitIdle}, which has no time limit. A
 * driver that never comes back from that call freezes the game for good and leaves nothing to go by. What
 * the game needs from the call is that the frames it has sent are finished, and that can be waited for
 * with a limit, the way the game itself does once per frame.
 */
public final class SurfaceWatch {
	private static final int KEPT = 24;
	private static final long WAIT_NANOS = 4_000_000_000L;
	private static final int LOGGED_REBUILDS = 4;

	private record Event(long at, String what) {
	}

	private static final ArrayDeque<Event> EVENTS = new ArrayDeque<>();
	private static volatile VulkanDevice device;
	private static volatile long presented;
	private static int rebuilds;
	private static int requests;

	/** When the display is looked at once more after the first frame, see {@link #frameStarted}. */
	private static final long[] CHECK_AFTER_NANOS = {10_000_000_000L, 40_000_000_000L};
	private static long firstFrameAt;
	private static int checksDone;
	private static long lastCheckAt;
	private static long lastCheckPresented;
	private static volatile long framesStarted;
	/** How often each image of the swapchain was handed out since it was made. */
	private static final int[] IMAGE_USE = new int[8];
	private static volatile int images;
	private static volatile String swapchain = "none";
	private static volatile boolean driverFullscreenRuledOut;
	/** Every answer to an acquire or a present that was not plain success, and how often it came. */
	private static final Map<String, Integer> UNUSUAL = new LinkedHashMap<>();

	private SurfaceWatch() {
	}

	private static void note(String what) {
		synchronized (EVENTS) {
			if (EVENTS.size() >= KEPT) EVENTS.removeFirst();
			EVENTS.addLast(new Event(System.nanoTime(), what));
		}
	}

	/** Something asked for the swapchain to be rebuilt at the next frame; the callers say what. */
	public static void invalidated() {
		StringBuilder callers = new StringBuilder();
		try {
			StackTraceElement[] stack = new Throwable().getStackTrace();
			int shown = 0;
			// The first two frames are this method and the hook that calls it.
			for (int i = 2; i < stack.length && shown < 6; i++) {
				String name = stack[i].getClassName();
				if (name.startsWith("java.") || name.startsWith("jdk.") || name.startsWith("org.spongepowered.")) continue;
				callers.append(shown++ == 0 ? "" : " < ").append(name.substring(name.lastIndexOf('.') + 1)).append('.').append(stack[i].getMethodName());
			}
		} catch (RuntimeException e) {
			callers.append('?');
		}
		String what = "a rebuild was asked for by " + callers;
		note(what);
		if (requests++ < LOGGED_REBUILDS) ReShader.LOGGER.info("Window surface: {}", what);
	}

	/** The game is about to make a swapchain; {@code rebuilding} when there is one already. */
	public static void configuring(VulkanDevice vulkanDevice, int width, int height, Object mode, boolean rebuilding, int oldWidth, int oldHeight) {
		device = vulkanDevice;
		String what = rebuilding
			? "rebuilding the swapchain: " + oldWidth + "x" + oldHeight + " to " + width + "x" + height + ", " + mode + ", after " + presented + " frames shown"
			: "making the first swapchain: " + width + "x" + height + ", " + mode;
		note(what);
		swapchain = width + "x" + height + " " + mode;
		// A window being dragged to a new size rebuilds every frame; the first few say enough.
		if (rebuilding && rebuilds++ < LOGGED_REBUILDS) ReShader.LOGGER.info("Window surface: {}", what);
	}

	public static void configured(int imageCount) {
		note("swapchain ready, " + imageCount + " images");
		boolean first = images == 0;
		images = imageCount;
		synchronized (IMAGE_USE) {
			java.util.Arrays.fill(IMAGE_USE, 0);
		}
		if (first) {
			ReShader.LOGGER.info("Window surface: first swapchain {}, {} images{}; window {}", swapchain, imageCount,
				driverFullscreenRuledOut ? ", driver fullscreen ruled out" : "", windowState());
		}
	}

	/** A swapchain is being made that tells the driver to leave the screen to the desktop. */
	public static void noDriverFullscreen() {
		driverFullscreenRuledOut = true;
	}

	/** The game got that image of the swapchain to show the frame in. */
	public static void image(int index) {
		synchronized (IMAGE_USE) {
			if (index >= 0) IMAGE_USE[Math.min(index, IMAGE_USE.length - 1)]++;
		}
	}

	/**
	 * The game starts a frame. A while after the first one, what the game believes it is showing goes into
	 * the log, once or twice: a screen that shows something else while the game runs on (stays black,
	 * flickers, keeps an old picture) leaves no other trace, and this says which side of the window the
	 * fault is on.
	 */
	public static void frameStarted() {
		framesStarted++;
		if (checksDone >= CHECK_AFTER_NANOS.length) return;
		long now = System.nanoTime();
		if (firstFrameAt == 0L) {
			firstFrameAt = now;
			lastCheckAt = now;
			return;
		}
		if (now - firstFrameAt < CHECK_AFTER_NANOS[checksDone]) return;
		checksDone++;
		try {
			long shown = presented;
			double seconds = Math.max(0.001, (now - lastCheckAt) / 1.0e9);
			String rate = String.format(java.util.Locale.ROOT, "%.0f", (shown - lastCheckPresented) / seconds);
			lastCheckAt = now;
			lastCheckPresented = shown;
			ReShader.LOGGER.info("Display check {} s after the first frame: {} a second lately; {}; window {}; {}",
				(now - firstFrameAt) / 1_000_000_000L, rate, counters(), windowState(), gameState());
		} catch (RuntimeException | LinkageError e) {
			ReShader.LOGGER.warn("Display check failed", e);
		}
	}

	/** Frames, swapchain images and unusual answers; reads no graphics or window state. */
	private static String counters() {
		StringBuilder out = new StringBuilder();
		out.append(presented).append(" of ").append(framesStarted).append(" frames shown; swapchain ").append(swapchain);
		synchronized (IMAGE_USE) {
			out.append(", images used");
			for (int i = 0; i < Math.min(Math.max(images, 1), IMAGE_USE.length); i++) out.append(i == 0 ? " " : "/").append(IMAGE_USE[i]);
		}
		out.append(", rebuilt ").append(rebuilds).append(" times");
		if (driverFullscreenRuledOut) out.append(", driver fullscreen ruled out");
		synchronized (UNUSUAL) {
			if (UNUSUAL.isEmpty()) {
				out.append("; every acquire and present succeeded");
			} else {
				out.append("; other answers:");
				UNUSUAL.forEach((name, count) -> out.append(' ').append(name).append(" x").append(count));
			}
		}
		return out.toString();
	}

	private static void unusual(String what) {
		synchronized (UNUSUAL) {
			if (UNUSUAL.size() < 16 || UNUSUAL.containsKey(what)) UNUSUAL.merge(what, 1, Integer::sum);
		}
	}

	private static String windowState() {
		try {
			Minecraft client = Minecraft.getInstance();
			Window window = client == null ? null : client.getWindow();
			if (window == null) return "unknown";
			return window.getWidth() + "x" + window.getHeight()
				+ (window.isExclusiveFullscreen() ? " exclusive fullscreen" : client.options.fullscreen().get() ? " fullscreen" : " windowed")
				+ (window.isIconified() ? ", minimised" : "")
				+ (window.isFocused() ? ", focused" : ", not focused")
				+ ", vsync " + (client.options.enableVsync().get() ? "on" : "off")
				+ ", frame limit " + client.options.framerateLimit().get();
		} catch (RuntimeException e) {
			return "unknown (" + e + ")";
		}
	}

	/** What the game is drawing: the loading screen, a menu, a world. */
	private static String gameState() {
		try {
			Minecraft client = Minecraft.getInstance();
			Object overlay = client.gui.overlay();
			Object screen = client.gui.screen();
			return (overlay != null ? "the game is drawing " + overlay.getClass().getSimpleName() + " (loading " + (client.isGameLoadFinished() ? "finished" : "NOT finished") + ")"
				: "the game is drawing " + (screen != null ? screen.getClass().getSimpleName() : "no menu"))
				+ (client.level != null ? ", in a world" : ", no world");
		} catch (RuntimeException e) {
			return "game state unknown (" + e + ")";
		}
	}

	/** The result of vkAcquireNextImageKHR; only what is not plain success is worth keeping. */
	public static int acquired(int result) {
		if (result != 0) {
			note("acquiring an image returned " + name(result));
			unusual("acquire " + name(result));
		}
		return result;
	}

	/** The result of vkQueuePresentKHR. */
	public static int presentedWith(int result) {
		if (result == 0) {
			presented++;
		} else {
			note("presenting returned " + name(result));
			unusual("present " + name(result));
		}
		return result;
	}

	private static String name(int result) {
		return switch (result) {
			case 1 -> "VK_NOT_READY";
			case 2 -> "VK_TIMEOUT";
			case 1000001003 -> "VK_SUBOPTIMAL_KHR";
			case -1000001004 -> "VK_ERROR_OUT_OF_DATE_KHR";
			case -1000000000 -> "VK_ERROR_SURFACE_LOST_KHR";
			case -1000255000 -> "VK_ERROR_FULL_SCREEN_EXCLUSIVE_MODE_LOST_EXT";
			case -4 -> "VK_ERROR_DEVICE_LOST";
			default -> "result " + result;
		};
	}

	/**
	 * Waits, with a limit, until the graphics card has finished every frame the game has sent.
	 *
	 * @return true when it has, so that the wait without a limit is not needed; false when the game should
	 *         wait the way it always does
	 */
	public static boolean awaitSentFrames(VulkanDevice vulkanDevice) {
		if (ReShader.config() == null || !ReShader.config().boundedSurfaceWait) return false;
		try {
			VulkanCommandEncoderAccessor encoder = (VulkanCommandEncoderAccessor) (Object) vulkanDevice.createCommandEncoder();
			long last = encoder.reshader$currentSubmitIndex() - 1L;
			long start = System.nanoTime();
			if (encoder.reshader$awaitSubmitCompletion(last, WAIT_NANOS)) {
				long millis = (System.nanoTime() - start) / 1_000_000L;
				note("sent frames were finished after " + millis + " ms");
				return true;
			}
			note("sent frames NOT finished after " + WAIT_NANOS / 1_000_000L + " ms");
			ReShader.LOGGER.error(
				"The graphics driver has not finished the last frame {} seconds after it was sent, while the window surface is being rebuilt. "
					+ "The game now waits for it without a time limit, as it would without ReShader; if the window stays frozen, this is where.\n{}",
				WAIT_NANOS / 1_000_000_000L, history()
			);
		} catch (RuntimeException | LinkageError e) {
			ReShader.LOGGER.warn("Could not wait for the sent frames with a time limit; the game waits its own way", e);
		}
		return false;
	}

	/** What was recorded about the surface and the window, for a freeze report. Reads no graphics state. */
	public static String history() {
		StringBuilder out = new StringBuilder("Window surface\n");
		try {
			Minecraft client = Minecraft.getInstance();
			Window window = client == null ? null : client.getWindow();
			if (window != null) {
				out.append("  window ").append(window.getWidth()).append('x').append(window.getHeight())
					.append(window.isExclusiveFullscreen() ? ", exclusive fullscreen" : "")
					.append(window.isIconified() ? ", minimised" : "")
					.append(window.isFocused() ? ", focused" : ", not focused")
					.append("; vsync ").append(client.options.enableVsync().get() ? "on" : "off")
					.append(", frame limit ").append(client.options.framerateLimit().get()).append('\n');
			}
		} catch (RuntimeException e) {
			out.append("  (window state unavailable: ").append(e).append(")\n");
		}
		out.append("  ").append(counters()).append('\n');
		try {
			out.append("  ").append(gameState()).append('\n');
		} catch (RuntimeException e) {
			out.append("  (game state unavailable: ").append(e).append(")\n");
		}
		long now = System.nanoTime();
		synchronized (EVENTS) {
			if (EVENTS.isEmpty()) out.append("  nothing recorded (the game is not on Vulkan, or has not made a surface yet)\n");
			for (Event event : EVENTS) {
				out.append("  ").append(String.format("%8.1f s ago  ", (now - event.at) / 1.0e9)).append(event.what).append('\n');
			}
		}
		return out.toString();
	}

	/**
	 * How far the graphics card has come with what the game has sent it. This asks the driver, from another
	 * thread than the one that is stuck; a driver that is stuck as a whole may not answer, so a freeze
	 * report writes everything else first.
	 */
	public static String gpuProgress() {
		VulkanDevice vulkanDevice = device;
		if (vulkanDevice == null) return "Graphics card progress: unknown (no Vulkan surface was made)";
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VulkanCommandEncoderAccessor encoder = (VulkanCommandEncoderAccessor) (Object) vulkanDevice.createCommandEncoder();
			long sent = encoder.reshader$currentSubmitIndex() - 1L;
			LongBuffer value = stack.callocLong(1);
			int result = VK12.vkGetSemaphoreCounterValue(vulkanDevice.vkDevice(), encoder.reshader$submitSemaphore(), value);
			if (result != 0) return "Graphics card progress: the driver answered " + name(result);
			long done = value.get(0);
			return "Graphics card progress: finished batch " + done + " of " + sent + " sent. "
				+ (done >= sent
					? "Everything the game sent is finished. If the thread is stuck in a Vulkan call, the driver is waiting for something other than drawing commands (presenting to the window, most likely)."
					: "A batch of drawing commands has not finished. If the thread is stuck in a Vulkan call, the graphics card or its driver is stuck in that batch, or the batch waits for an image of the window that never comes.");
		} catch (RuntimeException | LinkageError e) {
			return "Graphics card progress: could not be read (" + e + ")";
		}
	}
}
