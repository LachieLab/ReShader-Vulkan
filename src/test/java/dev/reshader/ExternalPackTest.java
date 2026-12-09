package dev.reshader;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stress test against real third-party packs. Packs are not part of the repository; point the
 * {@code reshader.testPacks} system property at one or more pack paths (separated by the path
 * separator) to run it.
 */
class ExternalPackTest {
	@Test
	void externalPacksTranslateAndCompile() throws Exception {
		String property = System.getProperty("reshader.testPacks", "");
		Assumptions.assumeFalse(property.isBlank(), "no external packs configured");

		StringBuilder report = new StringBuilder();
		int failed = 0;

		for (String entry : property.split(java.io.File.pathSeparator)) {
			Path path = Path.of(entry);
			if (!Files.exists(path)) continue;

			java.util.Set<String> missing = PackCompileHarness.missingFeatures(path);
			if (!missing.isEmpty()) {
				report.append(label(path)).append(": not used, it requires ").append(new java.util.TreeSet<>(missing)).append('\n');
				continue;
			}

			for (String dimension : new String[]{"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"}) {
				List<String> compiled = new ArrayList<>();
				List<PackCompileHarness.Failure> failures = PackCompileHarness.compileAll(path, dimension, Map.of(), compiled);
				report.append(label(path)).append(" [").append(dimension).append("]: ").append(compiled.size()).append(" ok, ")
					.append(failures.size()).append(" failed\n");

				for (PackCompileHarness.Failure f : failures) {
					failed++;
					report.append("  ").append(f.program()).append(" (").append(f.stage()).append("): ");
					String msg = f.message();
					String[] lines = msg.split("\n");
					for (int i = 0; i < Math.min(lines.length, 6); i++) report.append(i == 0 ? "" : "      ").append(lines[i]).append('\n');
					if (!f.source().isEmpty()) {
						Path dump = Path.of(System.getProperty("java.io.tmpdir"), "reshader-fail-" + label(path).replaceAll("[^A-Za-z0-9._-]", "_") + "-" + dimension.replace("minecraft:", "") + "-" + f.program() + "." + f.stage() + ".glsl");
						Files.writeString(dump, f.source());
					}
				}
			}
		}

		System.out.println(report);
		assertTrue(failed == 0, "pack programs failed:\n" + report);
	}

	/** The file's name, with its folder's where the name alone says nothing. */
	private static String label(Path path) {
		Path parent = path.toAbsolutePath().getParent();
		return parent == null ? path.getFileName().toString() : parent.getFileName() + "/" + path.getFileName();
	}
}
