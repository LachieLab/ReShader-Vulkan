package dev.reshader.pack;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Choices of the owner about what Pumice does as it comes. */
class PumiceDefaultsTest {
	private static final Path SHADERS = Path.of("shaderpack/Pumice/shaders");

	private static ShaderPack pumice(Map<String, String> overrides) {
		return ShaderPack.open(PackSource.ofShadersDirectory("Pumice", SHADERS), overrides, new HashMap<>());
	}

	/** They lie where the glow of a lamp is and not below the lamp, so they are there only for who asks for them. */
	@Test
	void lightReflectionsAreOffUntilAskedFor() throws Exception {
		try (ShaderPack pack = pumice(new HashMap<>())) {
			assertNotNull(pack.allOptions().get("LIGHT_SHEEN"), "the option is still there");
			assertEquals("false", pack.optionValue("LIGHT_SHEEN"));
		}
		try (ShaderPack pack = pumice(new HashMap<>(Map.of("LIGHT_SHEEN", "true")))) {
			assertEquals("true", pack.optionValue("LIGHT_SHEEN"));
		}
		List<String> profiles = Files.readAllLines(SHADERS.resolve("shaders.properties")).stream().filter(line -> line.startsWith("profile.")).toList();
		assertEquals(3, profiles.size());
		for (String profile : profiles) assertTrue(List.of(profile.split("[ =]")).contains("!LIGHT_SHEEN"), profile);
	}

	/** The owner finds the game's textures too contrasty and sharp as they are (2027-01-02). */
	@Test
	void texturesAreSoftAndNotSharpened() throws Exception {
		try (ShaderPack pack = pumice(new HashMap<>())) {
			assertEquals("40", pack.optionValue("TEXTURE_SOFTNESS"));
			assertEquals("0", pack.optionValue("SHARPENING"));
		}
	}
}
