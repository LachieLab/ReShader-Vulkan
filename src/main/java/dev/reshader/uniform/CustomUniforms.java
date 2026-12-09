package dev.reshader.uniform;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The uniforms a pack defines itself in {@code shaders.properties}
 * ({@code uniform.<type>.<name> = <expression>} and {@code variable.<type>.<name> = ...}).
 *
 * <p>The uniforms live in one std140 block ("RsCustom") that is evaluated on the CPU once per
 * frame from the values of the standard uniforms.
 */
public final class CustomUniforms {
	public static final String BLOCK_NAME = "RsCustom";

	private static final class Entry {
		String name;
		String type;
		boolean uniform;
		Expression.Node node;
		final double[] value = new double[4];
		int size;
		int offset = -1;
	}

	private final UniformBlock block = new UniformBlock(BLOCK_NAME, "rs_c_");
	private final List<Entry> entries = new ArrayList<>();
	private final Expression.Clock clock = new Expression.Clock();
	private final ByteBuffer frameData;

	/**
	 * @param definitions the {@code uniform.*} and {@code variable.*} properties in file order, with
	 *                    their full keys
	 * @param frameData   backing store of the standard uniform block; read when evaluating
	 * @param constants   resolves names that are neither uniforms nor variables (pack options,
	 *                    biome ids, ...) to a number, or null
	 */
	public CustomUniforms(Map<String, String> definitions, ByteBuffer frameData, Function<String, Double> constants, Consumer<String> warnings) {
		this.frameData = frameData;
		Map<String, Entry> byName = new HashMap<>();

		Expression.Scope scope = name -> {
			Entry custom = byName.get(name);
			if (custom != null) return new CustomRef(custom);
			UniformBlock.Entry builtin = BuiltinUniforms.get(name);
			if (builtin != null && builtinComponents(builtin.type()) > 0) return new BuiltinRef(this.frameData, builtin);
			Double constant = constants.apply(name);
			return constant == null ? null : Expression.constant(constant);
		};

		for (Map.Entry<String, String> def : definitions.entrySet()) {
			String[] key = def.getKey().split("\\.");
			if (key.length != 3) continue;
			boolean uniform = key[0].equals("uniform");
			if (!uniform && !key[0].equals("variable")) continue;

			Entry e = new Entry();
			e.uniform = uniform;
			e.type = key[1].trim();
			e.name = key[2].trim();
			e.size = componentCount(e.type);
			if (e.size == 0) {
				warnings.accept("Custom uniform " + e.name + " has unsupported type " + e.type);
				continue;
			}

			try {
				e.node = Expression.parse(def.getValue(), scope, this.clock);
				if (e.node.size != e.size && e.node.size != 1) {
					warnings.accept("Custom uniform " + e.name + ": expression has " + e.node.size + " components, expected " + e.size);
					e.node = null;
				}
			} catch (Expression.ParseException ex) {
				warnings.accept("Custom uniform " + e.name + ": " + ex.getMessage());
			}

			// A uniform that failed to parse is still declared so that programs using it compile;
			// it stays zero.
			byName.put(e.name, e);
			this.entries.add(e);
		}

		// Largest alignment first keeps the block compact.
		for (int align : new int[]{16, 8, 4}) {
			for (Entry e : this.entries) {
				if (e.uniform && Std140.align(e.type) == align) this.block.add(e.name, e.type);
			}
		}
		for (Entry e : this.entries) {
			if (e.uniform) e.offset = this.block.offsetOf(e.name);
		}
	}

	public UniformBlock block() {
		return this.block;
	}

	public boolean isEmpty() {
		return this.block.isEmpty();
	}

	/** Evaluates every definition in order and writes the uniforms into {@code out}. */
	public void update(float deltaSeconds, ByteBuffer out) {
		this.clock.deltaSeconds = deltaSeconds;
		for (Entry e : this.entries) {
			if (e.node != null) {
				double[] v = e.node.eval();
				for (int i = 0; i < e.size; i++) {
					double x = v[Math.min(i, e.node.size - 1)];
					e.value[i] = Double.isFinite(x) ? x : 0.0;
				}
			}
			if (e.offset < 0) continue;
			switch (e.type) {
				case "bool" -> out.putInt(e.offset, e.value[0] != 0.0 ? 1 : 0);
				case "int" -> out.putInt(e.offset, (int) e.value[0]);
				default -> {
					for (int i = 0; i < e.size; i++) out.putFloat(e.offset + 4 * i, (float) e.value[i]);
				}
			}
		}
	}

	private static int componentCount(String type) {
		return switch (type) {
			case "bool", "int", "float" -> 1;
			case "vec2", "ivec2" -> 2;
			case "vec3", "ivec3" -> 3;
			case "vec4", "ivec4" -> 4;
			default -> 0;
		};
	}

	/** Matrices can be read too, one element at a time; they are stored column by column. */
	private static int builtinComponents(String type) {
		return type.equals("mat4") ? 16 : componentCount(type);
	}

	private static final class CustomRef extends Expression.Node {
		private final Entry entry;

		CustomRef(Entry entry) {
			super(entry.size);
			this.entry = entry;
		}

		@Override
		public double[] eval() {
			return this.entry.value;
		}
	}

	private static final class BuiltinRef extends Expression.Node {
		private final ByteBuffer data;
		private final int offset;
		private final boolean integer;

		BuiltinRef(ByteBuffer data, UniformBlock.Entry entry) {
			super(builtinComponents(entry.type()));
			this.data = data;
			this.offset = entry.offset();
			this.integer = entry.type().equals("int") || entry.type().equals("bool") || entry.type().startsWith("ivec");
		}

		@Override
		public double[] eval() {
			for (int i = 0; i < this.size; i++) {
				this.value[i] = this.integer ? this.data.getInt(this.offset + 4 * i) : this.data.getFloat(this.offset + 4 * i);
			}
			return this.value;
		}
	}
}
