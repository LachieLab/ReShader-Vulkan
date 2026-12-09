package dev.reshader.pack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderPackTest {
	private static void write(Path root, String path, String text) throws IOException {
		Path file = root.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	/** A pack whose skylight comes from a compute program when one option is on, and from plain code when it is off. */
	private static Path pack(Path root) throws IOException {
		write(root, "settings.glsl", """
			#define FANCY_SKYLIGHT
			#define SOFT_SHADOWS
			""");
		write(root, "world0/deferred.fsh", """
			#version 330 compatibility
			#include "/settings.glsl"
			void main() {
			#ifdef FANCY_SKYLIGHT
				gl_FragData[0] = vec4(1.0);
			#else
				gl_FragData[0] = vec4(0.5);
			#endif
			}
			""");
		write(root, "world0/deferred_a.csh", "#version 430\nvoid main() {}\n");
		write(root, "world0/composite.fsh", "#version 330 compatibility\n#include \"/settings.glsl\"\nvoid main() { gl_FragData[0] = vec4(1.0); }\n");
		write(root, "shaders.properties", """
			program.world0/deferred_a.enabled = FANCY_SKYLIGHT
			program.world0/composite.enabled = SOFT_SHADOWS
			""");
		return root;
	}

	@Test
	void optionsThatOnlySwitchComputeProgramsOnAreHeldOff(@TempDir Path dir) throws IOException {
		Path root = pack(dir.resolve("shaders"));
		try (ShaderPack pack = ShaderPack.open(PackSource.ofShadersDirectory("test", root), new HashMap<>(), new HashMap<>())) {
			assertEquals(Set.of("FANCY_SKYLIGHT"), pack.heldOff());
			assertEquals("false", pack.optionValue("FANCY_SKYLIGHT"));
			// An option that switches a fragment program stays as it is.
			assertEquals("true", pack.optionValue("SOFT_SHADOWS"));

			ProgramSource deferred = pack.program("world0", "deferred");
			assertNotNull(deferred);
			assertTrue(deferred.fragment().contains("vec4(0.5)"), deferred.fragment());
			assertNotNull(pack.program("world0", "composite"));
		}
	}

	@Test
	void theUsersChoiceDoesNotBringSuchAnOptionBack(@TempDir Path dir) throws IOException {
		Path root = pack(dir.resolve("shaders"));
		Map<String, String> chosen = new HashMap<>(Map.of("FANCY_SKYLIGHT", "true", "SOFT_SHADOWS", "false"));
		try (ShaderPack pack = ShaderPack.open(PackSource.ofShadersDirectory("test", root), chosen, new HashMap<>())) {
			assertEquals("false", pack.optionValue("FANCY_SKYLIGHT"));
			assertNull(pack.program("world0", "composite"));
			// What the user chose is left as they chose it, for when it is saved again.
			assertEquals("true", chosen.get("FANCY_SKYLIGHT"));
		}
	}
}
