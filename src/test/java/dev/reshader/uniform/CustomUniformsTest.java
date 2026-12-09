package dev.reshader.uniform;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomUniformsTest {
	private static double eval(String text) throws Expression.ParseException {
		return Expression.parse(text, name -> null, new Expression.Clock()).eval()[0];
	}

	@Test
	void arithmeticAndPrecedence() throws Exception {
		assertEquals(7.0, eval("1 + 2 * 3"));
		assertEquals(9.0, eval("(1 + 2) * 3"));
		assertEquals(1.0, eval("7 % 2"));
		assertEquals(-2.5, eval("-5 / 2.0"));
		assertEquals(0.5, eval(".5f"));
		assertEquals(1.0, eval("1 < 2 && 2 <= 2 && !(3 == 4) && 3 != 4"));
		assertEquals(1.0, eval("0 > 1 || true"));
	}

	@Test
	void functions() throws Exception {
		assertEquals(2.0, eval("if(0, 1, 2)"));
		assertEquals(3.0, eval("if(false, 1, true, 3, 4)"));
		assertEquals(1.0, eval("in(3, 1, 2, 3)"));
		assertEquals(0.0, eval("in(4, 1, 2, 3)"));
		assertEquals(1.0, eval("between(2, 1, 3)"));
		assertEquals(4.0, eval("max(1, 4, 2)"));
		assertEquals(0.25, eval("clamp(0.25, 0, 1)"));
		assertEquals(Math.PI, eval("pi"));
		assertEquals(0.5, eval("frac(2.5)"));
	}

	@Test
	void vectorsAndSwizzles() throws Exception {
		assertEquals(2.0, eval("vec3(1, 2, 3).y"));
		assertEquals(9.0, eval("(vec2(1, 2) * 3).y + vec3(4).z - 1"));
	}

	@Test
	void matrixElements() throws Exception {
		// Stored column by column; an element is named by row, then column.
		Expression.Scope scope = name -> name.equals("m") ? new Expression.Node(16) {
			@Override
			public double[] eval() {
				for (int i = 0; i < 16; i++) this.value[i] = i;
				return this.value;
			}
		} : null;
		assertEquals(5.0, Expression.parse("m.1.1", scope, new Expression.Clock()).eval()[0]);
		assertEquals(14.0, Expression.parse("1.0 * m.2.3 + 0", scope, new Expression.Clock()).eval()[0]);
		assertEquals(0.5 / Math.atan(0.25), Expression.parse("1.0 / atan(1.0 / m.0.1) * 0.5", scope, new Expression.Clock()).eval()[0], 1.0e-9);
	}

	@Test
	void smoothFollowsItsInput() throws Exception {
		Expression.Clock clock = new Expression.Clock();
		double[] target = {0.0};
		Expression.Node node = Expression.parse("smooth(1, x, 2, 4)", name -> name.equals("x") ? new Expression.Node(1) {
			@Override
			public double[] eval() {
				this.value[0] = target[0];
				return this.value;
			}
		} : null, clock);

		assertEquals(0.0, node.eval()[0]);
		target[0] = 1.0;
		clock.deltaSeconds = 2.0;
		assertEquals(0.99, node.eval()[0], 1e-6);
		target[0] = 0.0;
		clock.deltaSeconds = 4.0;
		assertEquals(0.0099, node.eval()[0], 1e-6);
	}

	@Test
	void blockIsEvaluatedInOrder() {
		ByteBuffer frame = ByteBuffer.allocate(BuiltinUniforms.blockSize()).order(ByteOrder.nativeOrder());
		frame.putInt(BuiltinUniforms.offsetOf("frameCounter"), 13);
		frame.putInt(BuiltinUniforms.offsetOf("eyeBrightness") + 4, 120);
		frame.putFloat(BuiltinUniforms.offsetOf("cameraPosition"), 5.0f);

		Map<String, String> defs = new LinkedHashMap<>();
		defs.put("uniform.float.framemod8", "frameCounter % 8");
		defs.put("variable.float.half", "eyeBrightness.y / 240.0");
		defs.put("uniform.float.bright", "half * 2 + cameraPosition.x");
		defs.put("uniform.vec3.tint", "vec3(1, half, QUALITY)");
		defs.put("uniform.bool.flag", "in(biome, BIOME_PLAINS)");
		defs.put("uniform.int.broken", "nonsense(");

		List<String> warnings = new ArrayList<>();
		CustomUniforms uniforms = new CustomUniforms(defs, frame, name -> switch (name) {
			case "QUALITY" -> 3.0;
			case "BIOME_PLAINS" -> 0.0;
			default -> null;
		}, warnings::add);

		assertEquals(1, warnings.size());
		UniformBlock block = uniforms.block();
		assertTrue(block.contains("broken"));
		assertFalse(block.contains("half"));

		ByteBuffer out = ByteBuffer.allocate(block.byteSize()).order(ByteOrder.nativeOrder());
		uniforms.update(0.05f, out);
		assertEquals(5.0f, out.getFloat(block.offsetOf("framemod8")));
		assertEquals(6.0f, out.getFloat(block.offsetOf("bright")));
		assertEquals(1.0f, out.getFloat(block.offsetOf("tint")));
		assertEquals(0.5f, out.getFloat(block.offsetOf("tint") + 4));
		assertEquals(3.0f, out.getFloat(block.offsetOf("tint") + 8));
		assertEquals(1, out.getInt(block.offsetOf("flag")));
		assertEquals(0, out.getInt(block.offsetOf("broken")));
	}
}
