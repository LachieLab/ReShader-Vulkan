package dev.reshader.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The shader pack that ships inside the mod, and its place in the shaderpacks folder.
 *
 * <p>The pack has the mod's version in its file name ({@code Pumice-<version>.zip}), so every version of
 * the mod brings a file of another name. The copy the version before put there makes way for it, and
 * what the user had set for that copy goes on to the new one.
 */
public final class BundledPack {
	/** The name the pack was installed under before it carried a version. */
	public static final String UNVERSIONED_NAME = "Pumice.zip";

	private static final String FOLDER = "/reshader/packs/";
	/** What a file the mod installed can be called. Nothing of another name is ever removed. */
	private static final Pattern OWN_NAME = Pattern.compile("Pumice(-[0-9A-Za-z.+_-]+)?\\.zip");

	private BundledPack() {
	}

	/**
	 * What {@link #place} did.
	 *
	 * @param name the file the pack is in now
	 * @param written whether that file had to be written
	 * @param previous the name an earlier version installed the pack under, when that is another name; else null
	 * @param removed whether a file of that earlier name was there and has been removed
	 * @param optionsMoved whether the settings saved for the earlier name were handed on to the new one
	 */
	public record Placed(String name, boolean written, String previous, boolean removed, boolean optionsMoved) {
	}

	/** File name of the pack inside this mod, as the build wrote it down; null when there is none. */
	public static String name() {
		try (InputStream in = BundledPack.class.getResourceAsStream(FOLDER + "bundled.txt")) {
			if (in == null) return null;
			String name = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
			return OWN_NAME.matcher(name).matches() ? name : null;
		} catch (IOException e) {
			return null;
		}
	}

	/** The pack itself; null when the mod has no file of that name. */
	public static byte[] data(String name) throws IOException {
		try (InputStream in = BundledPack.class.getResourceAsStream(FOLDER + name)) {
			return in == null ? null : in.readAllBytes();
		}
	}

	/**
	 * Writes the pack into the shaderpacks folder unless that exact file is there already, and clears away
	 * the copy an earlier version of the mod left under another name.
	 *
	 * @param packs the shaderpacks folder
	 * @param name the file name of the pack
	 * @param data the pack
	 * @param installedBefore the name the mod last installed the pack under; null or empty when it kept no
	 *     record, which is the case for the versions that called it {@link #UNVERSIONED_NAME}
	 */
	public static Placed place(Path packs, String name, byte[] data, String installedBefore) throws IOException {
		Path target = packs.resolve(name);
		boolean written = false;
		if (!(Files.isRegularFile(target) && Files.size(target) == data.length && Arrays.equals(Files.readAllBytes(target), data))) {
			Files.write(target, data);
			written = true;
		}

		String previous = installedBefore == null || installedBefore.isBlank() ? UNVERSIONED_NAME : installedBefore.trim();
		// The record is a line in a file anyone can edit: only a name the mod could have chosen is acted on.
		if (previous.equals(name) || !OWN_NAME.matcher(previous).matches()) return new Placed(name, written, null, false, false);

		// Settings are kept next to a pack, under its name plus ".txt". Settings already there for the new name win.
		boolean optionsMoved = false;
		Path oldOptions = packs.resolve(previous + ".txt");
		Path options = packs.resolve(name + ".txt");
		if (Files.isRegularFile(oldOptions) && !Files.exists(options)) {
			Files.move(oldOptions, options);
			optionsMoved = true;
		}

		Path old = packs.resolve(previous);
		boolean removed = Files.isRegularFile(old);
		if (removed) Files.delete(old);
		return new Placed(name, written, previous, removed, optionsMoved);
	}
}
