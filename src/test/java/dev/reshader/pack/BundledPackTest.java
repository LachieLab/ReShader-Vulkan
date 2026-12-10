package dev.reshader.pack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BundledPackTest {
	private static final String NAME = "Pumice-0.2.0.zip";
	private static final byte[] DATA = "the new pack".getBytes(StandardCharsets.UTF_8);

	@Test
	void anEmptyFolderGetsThePack(@TempDir Path packs) throws IOException {
		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, "");

		assertTrue(placed.written());
		// Without a record the earlier name is taken to be the one without a version; nothing of it is there.
		assertEquals(BundledPack.UNVERSIONED_NAME, placed.previous());
		assertFalse(placed.removed());
		assertFalse(placed.optionsMoved());
		assertArrayEquals(DATA, Files.readAllBytes(packs.resolve(NAME)));
	}

	@Test
	void theSamePackIsNotWrittenAgain(@TempDir Path packs) throws IOException {
		BundledPack.place(packs, NAME, DATA, "");

		BundledPack.Placed again = BundledPack.place(packs, NAME, DATA, NAME);

		assertFalse(again.written());
		assertNull(again.previous());
	}

	@Test
	void aChangedPackIsPutBack(@TempDir Path packs) throws IOException {
		Files.writeString(packs.resolve(NAME), "edited by hand");

		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, NAME);

		assertTrue(placed.written());
		assertArrayEquals(DATA, Files.readAllBytes(packs.resolve(NAME)));
	}

	/** What a version up to 0.1.0-alpha.7 leaves behind: Pumice.zip, its settings, and no record. */
	@Test
	void thePackWithoutAVersionMakesWay(@TempDir Path packs) throws IOException {
		Files.writeString(packs.resolve("Pumice.zip"), "the old pack");
		Files.writeString(packs.resolve("Pumice.zip.txt"), "BLOOM_LEVEL=4\n");

		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, "");

		assertEquals(BundledPack.UNVERSIONED_NAME, placed.previous());
		assertTrue(placed.removed());
		assertTrue(placed.optionsMoved());
		assertFalse(Files.exists(packs.resolve("Pumice.zip")));
		assertFalse(Files.exists(packs.resolve("Pumice.zip.txt")));
		assertEquals("BLOOM_LEVEL=4\n", Files.readString(packs.resolve(NAME + ".txt")));
		assertArrayEquals(DATA, Files.readAllBytes(packs.resolve(NAME)));
	}

	@Test
	void thePackOfAnEarlierVersionMakesWay(@TempDir Path packs) throws IOException {
		Files.writeString(packs.resolve("Pumice-0.1.0-alpha.8.zip"), "the old pack");
		Files.writeString(packs.resolve("Pumice-0.1.0-alpha.8.zip.txt"), "SHADOWS=false\n");

		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, "Pumice-0.1.0-alpha.8.zip");

		assertEquals("Pumice-0.1.0-alpha.8.zip", placed.previous());
		assertTrue(placed.removed());
		assertTrue(placed.optionsMoved());
		assertFalse(Files.exists(packs.resolve("Pumice-0.1.0-alpha.8.zip")));
		assertEquals("SHADOWS=false\n", Files.readString(packs.resolve(NAME + ".txt")));
	}

	/** The earlier name is reported even when its file is gone, so that a choice of it can follow. */
	@Test
	void anEarlierNameWithoutItsFileIsStillReported(@TempDir Path packs) throws IOException {
		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, "Pumice-0.1.0-alpha.8.zip");

		assertEquals("Pumice-0.1.0-alpha.8.zip", placed.previous());
		assertFalse(placed.removed());
		assertFalse(placed.optionsMoved());
	}

	@Test
	void settingsAlreadyMadeForTheNewNameAreKept(@TempDir Path packs) throws IOException {
		Files.writeString(packs.resolve("Pumice.zip"), "the old pack");
		Files.writeString(packs.resolve("Pumice.zip.txt"), "BLOOM_LEVEL=4\n");
		Files.writeString(packs.resolve(NAME + ".txt"), "BLOOM_LEVEL=2\n");

		BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, "");

		assertFalse(placed.optionsMoved());
		assertTrue(placed.removed());
		assertEquals("BLOOM_LEVEL=2\n", Files.readString(packs.resolve(NAME + ".txt")));
		assertEquals("BLOOM_LEVEL=4\n", Files.readString(packs.resolve("Pumice.zip.txt")));
	}

	@Test
	void otherPacksAndCopiesAreLeftAlone(@TempDir Path packs) throws IOException {
		Files.writeString(packs.resolve("Pumice-mine.zip"), "a copy the user changed");
		Files.writeString(packs.resolve("Pumice-0.1.0-alpha.6.zip"), "a download of another version");
		Files.writeString(packs.resolve("Other.zip"), "another pack");
		Files.writeString(packs.resolve("Other.zip.txt"), "A=1\n");

		BundledPack.place(packs, NAME, DATA, "Pumice-0.1.0-alpha.8.zip");

		assertTrue(Files.exists(packs.resolve("Pumice-mine.zip")));
		assertTrue(Files.exists(packs.resolve("Pumice-0.1.0-alpha.6.zip")));
		assertTrue(Files.exists(packs.resolve("Other.zip")));
		assertTrue(Files.exists(packs.resolve("Other.zip.txt")));
	}

	/** The record is read from a settings file; a line that is not a name of the pack removes nothing. */
	@Test
	void aRecordThatIsNotAPackNameRemovesNothing(@TempDir Path folder) throws IOException {
		Path packs = Files.createDirectory(folder.resolve("shaderpacks"));
		Files.writeString(folder.resolve("options.zip"), "not ours");
		Files.writeString(packs.resolve("Other.zip"), "another pack");

		for (String record : new String[] {"../options.zip", "Other.zip", "Pumice/../Other.zip", "Pumice.zip.txt"}) {
			BundledPack.Placed placed = BundledPack.place(packs, NAME, DATA, record);
			assertNull(placed.previous(), record);
			assertFalse(placed.removed(), record);
		}

		assertTrue(Files.exists(folder.resolve("options.zip")));
		assertTrue(Files.exists(packs.resolve("Other.zip")));
	}

	/** The build puts the pack into the mod under its versioned name and writes that name down. */
	@Test
	void theModCarriesThePackUnderItsVersionedName() throws IOException {
		String name = BundledPack.name();
		assertNotNull(name, "reshader/packs/bundled.txt");
		assertTrue(name.matches("Pumice-\\d+\\.\\d+\\.\\d+.*\\.zip"), name);
		String version = name.substring("Pumice-".length(), name.length() - ".zip".length());

		byte[] data = BundledPack.data(name);
		assertNotNull(data, name);
		String firstLine = null;
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
			for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
				if (!entry.getName().equals("shaders/shaders.properties")) continue;
				firstLine = new String(zip.readAllBytes(), StandardCharsets.UTF_8).lines().findFirst().orElse("");
			}
		}
		assertEquals("# Pumice " + version + " - a light shader pack", firstLine);
	}
}
