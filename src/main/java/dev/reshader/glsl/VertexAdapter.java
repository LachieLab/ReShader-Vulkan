package dev.reshader.glsl;

import java.util.List;
import java.util.Set;

/**
 * Describes how the fixed-function style inputs a shader pack expects (gl_Vertex, gl_Normal,
 * gl_ModelViewMatrix, ...) are produced from whatever the host pipeline actually provides
 * (vanilla vertex formats and uniform blocks, Sodium's compact terrain format, or nothing at
 * all for full-screen passes).
 *
 * <p>Adapters emit GLSL that defines the {@code rs_*} names the translator substitutes for
 * the legacy built-ins.
 */
public interface VertexAdapter {
	/** A varying the adapter itself needs to carry from the vertex to the fragment stage. */
	record ExtraVarying(String type, String name, boolean flat) {
	}

	/** Binding name of the albedo texture ("gtexture" / "texture" / "tex" in pack code). */
	String albedoSampler();

	/** Binding name of the lightmap texture. */
	String lightmapSampler();

	/**
	 * Global declarations for the vertex stage: host uniform blocks, vertex inputs and the
	 * rs_* globals.
	 *
	 * @param used names of rs_* built-ins and adapter-provided uniforms the shader references
	 */
	String vertexDecls(Set<String> used);

	/** Statements run before the pack's main(): must assign every used rs_* input. */
	String vertexInit(Set<String> used);

	/** Statements run after the pack's main(), before the clip-space depth conversion. */
	String vertexPost(Set<String> used);

	/** Global declarations for the fragment stage. */
	String fragmentDecls(Set<String> used);

	/** Functions of the vertex stage that write the adapter's varyings. */
	default String vertexFunctions() {
		return "";
	}

	/** Functions of the fragment stage that read the adapter's varyings and the samplers. */
	default String fragmentFunctions() {
		return "";
	}

	/** Whether the adapter's own functions read the {@link #albedoSampler}, in both stages: it is then declared whether the pack does so or not. */
	default boolean readsAlbedo() {
		return false;
	}

	/** What takes the place of every read of the {@link #albedoSampler} in the pack's fragment stage, or null to leave them. */
	default String albedoRead() {
		return null;
	}

	/** Statements run before the pack's fragment main(). */
	String fragmentInit(Set<String> used);

	/** Statements run after the pack's fragment main() (alpha test and similar). */
	default String fragmentPost(Set<String> used) {
		return "";
	}

	default List<ExtraVarying> extraVaryings(Set<String> usedVertex, Set<String> usedFragment) {
		return List.of();
	}

	/**
	 * When true, the pack's vertex main() is invoked twice per vertex (line start and end) so
	 * the adapter can expand lines into screen-space quads.
	 */
	default boolean runsMainTwice(Set<String> used) {
		return false;
	}

	/** Statements run between the two invocations when {@link #runsMainTwice(Set)} is set. */
	default String vertexBetween(Set<String> used) {
		return "";
	}
}
