package dev.reshader.render;

import dev.reshader.ReShader;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Remembers which of the game's pipelines were drawn in which phase of a frame. A shader pack's
 * version of a pipeline is only built when the pipeline first draws something, which stalls the
 * frame that needs it; with this list the next pack, dimension or session builds them ahead of
 * time, in the background.
 *
 * <p>The list is kept in the config folder, one "phase pipeline" pair per line.
 */
public final class KnownVariants {
	/** Enough for the game and a large modpack; keeps a damaged or foreign file from running away. */
	private static final int LIMIT = 1024;

	public record Entry(String location, Phase phase) {
	}

	private static final Set<Entry> ENTRIES = new LinkedHashSet<>();
	private static Path file;
	private static boolean dirty;

	private KnownVariants() {
	}

	/** Reads the list a previous session left behind. */
	public static synchronized void load(Path path) {
		file = path;
		if (!Files.isRegularFile(path)) return;
		try {
			for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
				line = line.trim();
				int space = line.indexOf(' ');
				if (space <= 0 || line.startsWith("#") || ENTRIES.size() >= LIMIT) continue;
				Phase phase = phase(line.substring(0, space));
				String location = line.substring(space + 1).trim();
				if (phase != null && Identifier.tryParse(location) != null) ENTRIES.add(new Entry(location, phase));
			}
		} catch (IOException | RuntimeException e) {
			ReShader.LOGGER.warn("Could not read {}: {}", path, e.toString());
		}
	}

	private static Phase phase(String name) {
		for (Phase phase : Phase.VALUES) {
			if (phase.name().equals(name)) return phase;
		}
		return null;
	}

	/** Records that a pipeline drew something in a phase. */
	static synchronized void note(Identifier location, Phase phase) {
		if (ENTRIES.size() < LIMIT && ENTRIES.add(new Entry(location.toString(), phase))) dirty = true;
	}

	static synchronized List<Entry> entries() {
		return new ArrayList<>(ENTRIES);
	}

	/** Writes the list out if it has grown. */
	public static synchronized void save() {
		if (!dirty || file == null) return;
		dirty = false;
		StringBuilder text = new StringBuilder("# Pipelines ReShader builds ahead of time. Safe to delete.\n");
		for (Entry entry : ENTRIES) text.append(entry.phase().name()).append(' ').append(entry.location()).append('\n');
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, text.toString(), StandardCharsets.UTF_8);
		} catch (IOException | RuntimeException e) {
			ReShader.LOGGER.warn("Could not write {}: {}", file, e.toString());
		}
	}
}
