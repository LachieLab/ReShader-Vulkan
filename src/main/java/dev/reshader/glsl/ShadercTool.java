package dev.reshader.glsl;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;

import java.nio.ByteBuffer;

/**
 * Thin wrapper over shaderc for checking translated shaders outside the game's own pipeline
 * compiler.
 */
public final class ShadercTool {
	private static final int VULKAN_1_2 = 4202496;

	/**
	 * Kept for as long as the process runs. The compiler builds its tables of built-in names when the
	 * first one is made and throws them away with the last, which costs more than compiling a shader.
	 */
	private static long compiler;

	private ShadercTool() {
	}

	/**
	 * Compiles translated GLSL to SPIR-V with the same settings the game uses, discarding the
	 * result. Returns null on success or the compiler's error log.
	 */
	public static synchronized String validate(String name, String source, boolean fragment) {
		if (compiler == 0L) compiler = Shaderc.shaderc_compiler_initialize();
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
			MemoryUtil.memFree(src);
			MemoryUtil.memFree(file);
			MemoryUtil.memFree(entry);
		}
	}
}
