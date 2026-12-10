package dev.reshader.dev;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;

/**
 * Development aid: how much processor time the render thread spends per frame, in all and in the
 * parts ReShader adds. Inactive, and free, unless {@code -Dreshader.dev.profile=true} is given.
 * Time the thread spends waiting for the graphics card is not counted.
 */
public final class Profile {
	public static final boolean ON = Boolean.getBoolean("reshader.dev.profile");

	public static final int EXTRACT_CASTERS = 0, SUBMIT_CASTERS = 1, BEGIN_FRAME = 2, SHADOW_PREPARE = 3, SHADOW_TERRAIN = 4,
		SHADOW_FEATURES = 5, SHADOW_REST = 6, DEFERRED = 7, HANDS = 8, FINAL = 9, SWAP_PIPELINE = 10;
	private static final String[] NAMES = {
		"extract casters", "submit casters", "begin frame", "shadow prepare", "shadow terrain", "shadow features", "shadow rest",
		"deferred", "early hands", "final", "pipeline swaps"
	};

	private static final ThreadMXBean THREADS = ON ? ManagementFactory.getThreadMXBean() : null;
	private static final long[] total = new long[NAMES.length];
	private static final int[] calls = new int[NAMES.length];
	private static long frameStart;
	private static long frameTotal;
	private static long wallStart;
	private static int frames;

	private Profile() {
	}

	public static long start() {
		return ON ? THREADS.getCurrentThreadCpuTime() : 0L;
	}

	public static void end(int section, long start) {
		if (!ON) return;
		total[section] += THREADS.getCurrentThreadCpuTime() - start;
		calls[section]++;
	}

	/** Called once a frame, at the same point of each. */
	public static void frame() {
		if (!ON) return;
		long now = THREADS.getCurrentThreadCpuTime();
		if (frameStart != 0L) {
			frameTotal += now - frameStart;
			frames++;
		} else {
			wallStart = System.nanoTime();
		}
		frameStart = now;
	}

	/** What has been measured since the last report, per frame; then starts over. */
	public static String report() {
		if (!ON || frames == 0) return "no profile";
		StringBuilder sb = new StringBuilder();
		double seconds = (System.nanoTime() - wallStart) / 1.0e9;
		sb.append(String.format("%d frames in %.1f s (%.1f a second), render thread %.3f ms a frame", frames, seconds, frames / seconds, frameTotal / 1.0e6 / frames));
		for (int i = 0; i < NAMES.length; i++) {
			if (calls[i] == 0) continue;
			sb.append(String.format("; %s %.3f ms (%.1f calls)", NAMES[i], total[i] / 1.0e6 / frames, calls[i] / (double) frames));
			total[i] = 0L;
			calls[i] = 0;
		}
		frames = 0;
		frameTotal = 0L;
		frameStart = 0L;
		return sb.toString();
	}
}
