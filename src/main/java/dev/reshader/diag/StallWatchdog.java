package dev.reshader.diag;

import dev.reshader.ReShader;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

/**
 * Notices when the game's main thread stops making progress and writes down where every thread is.
 *
 * <p>A frozen window leaves nothing behind: no exception, no crash report, and the log simply ends. With
 * this, a freeze that lasts leaves a line in the log and a file in the logs folder that say what the
 * thread was waiting for, whether or not ReShader had anything to do with it.
 */
public final class StallWatchdog {
	/** A report is repeated this long after the last one while the thread still stands still. */
	private static final long REPEAT_NANOS = 60_000_000_000L;
	private static final int MAX_REPORTS = 3;
	private static final int FRAMES_IN_LOG = 40;

	private static volatile long lastBeat;
	private static volatile boolean started;
	private static volatile boolean closing;
	/** Saving and closing a large world takes its time without anything being wrong. */
	private static final long CLOSING_LIMIT_NANOS = 300_000_000_000L;

	private StallWatchdog() {
	}

	/** Called by the watched thread whenever it gets something done. */
	public static void beat() {
		lastBeat = System.nanoTime();
	}

	/** Called when the game starts to close: from here on it does not tick, and is given far longer. */
	public static void closing() {
		closing = true;
		beat();
	}

	/**
	 * Starts watching the calling thread.
	 *
	 * @param seconds how long it may stand still; nothing is watched when this is not positive
	 * @param folder where reports are written
	 * @param state a line describing what ReShader is set to do, for the report
	 */
	public static synchronized void start(int seconds, Path folder, Supplier<String> state) {
		if (started || seconds <= 0) return;
		started = true;
		beat();
		Thread watched = Thread.currentThread();
		Thread thread = new Thread(() -> watch(watched, seconds * 1_000_000_000L, folder, state), "ReShader stall watchdog");
		thread.setDaemon(true);
		thread.setPriority(Thread.MAX_PRIORITY);
		thread.start();
	}

	private static void watch(Thread watched, long limit, Path folder, Supplier<String> state) {
		int reports = 0;
		long reportedBeat = 0L;
		long reportedAt = 0L;
		try {
			while (watched.isAlive()) {
				Thread.sleep(1000L);
				long beat = lastBeat;
				long now = System.nanoTime();
				if (reportedBeat != 0L && beat != reportedBeat) {
					ReShader.LOGGER.warn("The {} is moving again after standing still for {} seconds", watched.getName(), (beat - reportedBeat) / 1_000_000_000L);
					reportedBeat = 0L;
				}
				if (now - beat < (closing ? Math.max(limit, CLOSING_LIMIT_NANOS) : limit) || reports >= MAX_REPORTS) continue;
				if (reportedBeat == beat && now - reportedAt < REPEAT_NANOS) continue;
				reportedBeat = beat;
				reportedAt = now;
				reports++;
				report(watched, (now - beat) / 1_000_000_000L, folder, state);
			}
		} catch (InterruptedException e) {
			// The game is closing.
		} catch (Throwable e) {
			ReShader.LOGGER.warn("The stall watchdog stopped", e);
		}
	}

	private static void report(Thread watched, long seconds, Path folder, Supplier<String> state) {
		StackTraceElement[] stack = watched.getStackTrace();
		StringBuilder top = new StringBuilder();
		for (int i = 0; i < stack.length && i < FRAMES_IN_LOG; i++) top.append("\n\tat ").append(stack[i]);
		if (stack.length > FRAMES_IN_LOG) top.append("\n\t... ").append(stack.length - FRAMES_IN_LOG).append(" more");

		Path file = null;
		try {
			Files.createDirectories(folder);
			file = folder.resolve("reshader-stall-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".txt");
			try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
				write(out, watched, seconds, state);
			}
		} catch (IOException | RuntimeException e) {
			ReShader.LOGGER.warn("Could not write the stall report", e);
			file = null;
		}
		ReShader.LOGGER.error(
			"The {} has not moved for {} seconds. It is here:{}\n{}",
			watched.getName(), seconds, top,
			file != null ? "Every thread is listed in " + file + " - please attach that file when reporting a freeze." : "The full report could not be written."
		);
		// Last, because it asks the graphics driver, and a driver that is stuck as a whole may not answer.
		String progress = SurfaceWatch.gpuProgress();
		ReShader.LOGGER.error("{}", progress);
		if (file != null) {
			try {
				Files.writeString(file, System.lineSeparator() + progress + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
			} catch (IOException | RuntimeException e) {
				ReShader.LOGGER.warn("Could not add to the stall report", e);
			}
		}
	}

	private static void write(PrintWriter out, Thread watched, long seconds, Supplier<String> state) {
		out.println("ReShader stall report, " + LocalDateTime.now());
		out.println("The thread \"" + watched.getName() + "\" has not moved for " + seconds + " seconds.");
		try {
			out.println(state.get());
		} catch (RuntimeException e) {
			out.println("(state unavailable: " + e + ")");
		}
		out.println("Java " + System.getProperty("java.vm.name") + " " + System.getProperty("java.version") + ", " + System.getProperty("os.name") + " " + System.getProperty("os.version"));
		out.println();

		ThreadMXBean threads = ManagementFactory.getThreadMXBean();
		long[] deadlocked = threads.findDeadlockedThreads();
		if (deadlocked != null && deadlocked.length > 0) {
			out.println("DEADLOCK between these threads:");
			for (ThreadInfo info : threads.getThreadInfo(deadlocked, true, true)) {
				if (info != null) out.println("  \"" + info.getThreadName() + "\" waits for " + info.getLockName() + " held by \"" + info.getLockOwnerName() + "\"");
			}
		} else {
			out.println("No deadlock between Java locks was found.");
		}
		out.println();
		try {
			out.println(SurfaceWatch.history());
		} catch (RuntimeException | LinkageError e) {
			out.println("(window surface state unavailable: " + e + ")");
			out.println();
		}

		ThreadInfo[] infos = threads.dumpAllThreads(threads.isObjectMonitorUsageSupported(), threads.isSynchronizerUsageSupported());
		// The watched thread first; it is the one the reader is after.
		for (ThreadInfo info : infos) {
			if (info.getThreadId() == watched.threadId()) writeThread(out, info);
		}
		for (ThreadInfo info : infos) {
			if (info.getThreadId() != watched.threadId()) writeThread(out, info);
		}
	}

	private static void writeThread(PrintWriter out, ThreadInfo info) {
		out.print("\"" + info.getThreadName() + "\" " + info.getThreadState());
		if (info.getLockName() != null) out.print(" on " + info.getLockName());
		if (info.getLockOwnerName() != null) out.print(" held by \"" + info.getLockOwnerName() + "\"");
		if (info.isInNative()) out.print(" (in native code)");
		out.println();
		StackTraceElement[] stack = info.getStackTrace();
		for (int i = 0; i < stack.length; i++) {
			out.println("\tat " + stack[i]);
			for (MonitorInfo monitor : info.getLockedMonitors()) {
				if (monitor.getLockedStackDepth() == i) out.println("\t- locked " + monitor);
			}
		}
		for (LockInfo lock : info.getLockedSynchronizers()) out.println("\t- holds " + lock);
		out.println();
	}
}
