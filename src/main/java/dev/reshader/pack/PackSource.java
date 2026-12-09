package dev.reshader.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Read access to the files of a shader pack, which is either a directory or a zip archive
 * containing a top-level "shaders" folder. Paths are always relative to that folder and use
 * forward slashes, e.g. "/lib/common.glsl" or "world-1/composite.fsh".
 */
public final class PackSource implements AutoCloseable {
	private final String name;
	private final Path root;
	private final FileSystem zipFs;

	private PackSource(String name, Path root, FileSystem zipFs) {
		this.name = name;
		this.root = root;
		this.zipFs = zipFs;
	}

	public static PackSource open(Path path) throws IOException {
		String name = path.getFileName().toString();

		if (Files.isDirectory(path)) {
			Path shaders = path.resolve("shaders");
			if (!Files.isDirectory(shaders)) throw new IOException("Not a shader pack (no shaders folder): " + path);
			return new PackSource(name, shaders, null);
		}

		FileSystem fs = FileSystems.newFileSystem(path, (ClassLoader) null);
		try {
			Path shaders = fs.getPath("shaders");
			if (!Files.isDirectory(shaders)) {
				// Some archives wrap the pack in a single top-level folder.
				try (Stream<Path> top = Files.list(fs.getPath("/"))) {
					shaders = top.map(p -> p.resolve("shaders")).filter(Files::isDirectory).findFirst().orElse(null);
				}
			}
			if (shaders == null) throw new IOException("Not a shader pack (no shaders folder): " + path);
			return new PackSource(name, shaders, fs);
		} catch (IOException | RuntimeException e) {
			fs.close();
			throw e;
		}
	}

	/** Wraps an already-resolved "shaders" directory (used for built-in packs and tests). */
	public static PackSource ofShadersDirectory(String name, Path shadersDirectory) {
		return new PackSource(name, shadersDirectory, null);
	}

	public String name() {
		return this.name;
	}

	private Path resolve(String path) {
		String p = normalize(path);
		return p.isEmpty() ? this.root : this.root.resolve(p);
	}

	/** Collapses "." and ".." segments and strips the leading slash. */
	public static String normalize(String path) {
		String[] parts = path.replace('\\', '/').split("/");
		List<String> out = new ArrayList<>(parts.length);
		for (String part : parts) {
			if (part.isEmpty() || part.equals(".")) continue;
			if (part.equals("..")) {
				if (!out.isEmpty()) out.remove(out.size() - 1);
				continue;
			}
			out.add(part);
		}
		return String.join("/", out);
	}

	public boolean exists(String path) {
		return Files.isRegularFile(this.resolve(path));
	}

	public boolean directoryExists(String path) {
		return Files.isDirectory(this.resolve(path));
	}

	/** Returns the file's text, or null when it does not exist. */
	public String readText(String path) {
		Path p = this.resolve(path);
		if (!Files.isRegularFile(p)) return null;
		try {
			byte[] bytes = Files.readAllBytes(p);
			String text = new String(bytes, StandardCharsets.UTF_8);
			if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
			return text.replace("\r\n", "\n").replace('\r', '\n');
		} catch (IOException e) {
			return null;
		}
	}

	public byte[] readBytes(String path) {
		Path p = this.resolve(path);
		if (!Files.isRegularFile(p)) return null;
		try {
			return Files.readAllBytes(p);
		} catch (IOException e) {
			return null;
		}
	}

	public InputStream openStream(String path) throws IOException {
		return Files.newInputStream(this.resolve(path));
	}

	/** Lists every regular file below the given directory, as normalized pack paths. */
	public List<String> listAll(String directory) {
		Path dir = this.resolve(directory);
		List<String> out = new ArrayList<>();
		if (!Files.isDirectory(dir)) return out;
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.filter(Files::isRegularFile).forEach(p -> out.add(this.root.relativize(p).toString().replace('\\', '/')));
		} catch (IOException e) {
			// partial listing is acceptable
		}
		return out;
	}

	@Override
	public void close() {
		if (this.zipFs != null) {
			try {
				this.zipFs.close();
			} catch (IOException ignored) {
				// nothing to do
			}
		}
	}
}
