package dev.reshader.glsl;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;

import java.nio.ByteBuffer;
import java.util.Map;

/**
 * Thin wrapper over shaderc for the two things ReShader needs outside the game's own pipeline
 * compiler: running the GLSL preprocessor on pack sources, and validating translated shaders.
 */
public final class ShadercTool {
	private static final int VULKAN_1_2 = 4202496;

	private ShadercTool() {
	}

	/**
	 * Runs the C preprocessor over GLSL source. Macro definitions are consumed; {@code #version}
	 * survives in the output.
	 */
	public static String preprocess(String name, String source, boolean fragment, Map<String, String> defines) {
		long compiler = Shaderc.shaderc_compiler_initialize();
		long options = Shaderc.shaderc_compile_options_initialize();
		ByteBuffer src = MemoryUtil.memUTF8(source, false);
		ByteBuffer file = MemoryUtil.memUTF8(name);
		ByteBuffer entry = MemoryUtil.memUTF8("main");

		try {
			for (Map.Entry<String, String> e : defines.entrySet()) {
				Shaderc.shaderc_compile_options_add_macro_definition(options, e.getKey(), e.getValue());
			}

			int kind = fragment ? Shaderc.shaderc_glsl_fragment_shader : Shaderc.shaderc_glsl_vertex_shader;
			long result = Shaderc.shaderc_compile_into_preprocessed_text(compiler, src, kind, file, entry, options);

			try {
				if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
					throw new TranslateException(name + ": preprocessing failed: " + Shaderc.shaderc_result_get_error_message(result));
				}

				ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
				return bytes == null ? "" : MemoryUtil.memUTF8(bytes);
			} finally {
				Shaderc.shaderc_result_release(result);
			}
		} finally {
			Shaderc.shaderc_compile_options_release(options);
			Shaderc.shaderc_compiler_release(compiler);
			MemoryUtil.memFree(src);
			MemoryUtil.memFree(file);
			MemoryUtil.memFree(entry);
		}
	}

	/**
	 * Compiles translated GLSL to SPIR-V with the same settings the game uses, discarding the
	 * result. Returns null on success or the compiler's error log.
	 */
	public static String validate(String name, String source, boolean fragment) {
		long compiler = Shaderc.shaderc_compiler_initialize();
		long options = Shaderc.shaderc_compile_options_initialize();
		ByteBuffer src = MemoryUtil.memUTF8(source, false);
		ByteBuffer file = MemoryUtil.memUTF8(name);
		ByteBuffer entry = MemoryUtil.memUTF8("main");

		try {
			Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, VULKAN_1_2);
			Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
			Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_zero);
			Shaderc.shaderc_compile_options_add_macro_definition(options, "RENDERPEARL_DEPTH_IS_ZERO_TO_ONE", "");

			int kind = fragment ? Shaderc.shaderc_glsl_fragment_shader : Shaderc.shaderc_glsl_vertex_shader;
			long result = Shaderc.shaderc_compile_into_spv(compiler, src, kind, file, entry, options);

			try {
				if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
					return Shaderc.shaderc_result_get_error_message(result);
				}
				return null;
			} finally {
				Shaderc.shaderc_result_release(result);
			}
		} finally {
			Shaderc.shaderc_compile_options_release(options);
			Shaderc.shaderc_compiler_release(compiler);
			MemoryUtil.memFree(src);
			MemoryUtil.memFree(file);
			MemoryUtil.memFree(entry);
		}
	}
}
