package dev.reshader.diag;

import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.reshader.ReShader;
import dev.reshader.mixin.VulkanCommandEncoderAccessor;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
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
		// A window being dragged to a new size rebuilds every frame; the first few say enough.
		if (rebuilding && rebuilds++ < LOGGED_REBUILDS) ReShader.LOGGER.info("Window surface: {}", what);
	}

	public static void configured() {
		note("swapchain ready");
	}

	/** The result of vkAcquireNextImageKHR; only what is not plain success is worth keeping. */
	public static int acquired(int result) {
		if (result != 0) note("acquiring an image returned " + name(result));
		return result;
	}

	/** The result of vkQueuePresentKHR. */
	public static int presentedWith(int result) {
		if (result == 0) presented++;
		else note("presenting returned " + name(result));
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
		out.append("  frames shown: ").append(presented).append('\n');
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
