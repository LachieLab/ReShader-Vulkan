package dev.reshader.uniform;

/** std140 size/alignment rules for the GLSL types ReShader places in uniform blocks. */
public final class Std140 {
	private Std140() {
	}

	public static int align(String type) {
		return switch (type) {
			case "float", "int", "uint", "bool" -> 4;
			case "vec2", "ivec2", "uvec2", "bvec2" -> 8;
			case "vec3", "ivec3", "uvec3", "bvec3", "vec4", "ivec4", "uvec4", "bvec4", "mat2", "mat3", "mat4" -> 16;
			default -> throw new IllegalArgumentException("Unsupported uniform block type: " + type);
		};
	}

	public static int size(String type) {
		return switch (type) {
			case "float", "int", "uint", "bool" -> 4;
			case "vec2", "ivec2", "uvec2", "bvec2" -> 8;
			case "vec3", "ivec3", "uvec3", "bvec3" -> 12;
			case "vec4", "ivec4", "uvec4", "bvec4" -> 16;
			case "mat2" -> 32;
			case "mat3" -> 48;
			case "mat4" -> 64;
			default -> throw new IllegalArgumentException("Unsupported uniform block type: " + type);
		};
	}

	public static boolean isBlockType(String type) {
		return switch (type) {
			case "float", "int", "uint", "bool", "vec2", "ivec2", "uvec2", "bvec2", "vec3", "ivec3", "uvec3", "bvec3",
				 "vec4", "ivec4", "uvec4", "bvec4", "mat2", "mat3", "mat4" -> true;
			default -> false;
		};
	}

	/** Array elements are rounded up to vec4 alignment in std140. */
	public static int arrayStride(String type) {
		int size = size(type);
		return (size + 15) & ~15;
	}

	public static int alignUp(int offset, int alignment) {
		return (offset + alignment - 1) & -alignment;
	}
}
