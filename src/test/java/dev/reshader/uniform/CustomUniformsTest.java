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
	void blendingGoesByEitherLoadersName() throws Exception {
		// OptiFine blends with lerp(t, a, b), Iris with mix(a, b, t); packs written for both ask for whichever is there.
		assertEquals(2.5, eval("mix(2, 4, 0.25)"));
		assertEquals(2.5, eval("lerp(0.25, 2, 4)"));
		assertEquals(6.0, eval("mix(vec2(0, 4), vec2(2, 8), 0.5).y"));
		assertEquals(0.5, eval("smoothstep(0, 2, 1)"));
		assertEquals(1.0, eval("step(1, 2)"));
		assertEquals(5.0, eval("length(vec2(3, 4))"));
		assertEquals(11.0, eval("dot(vec2(1, 2), vec2(3, 4))"));
		assertEquals(1.0, eval("cross(vec3(1, 0, 0), vec3(0, 1, 0)).z"));
		assertEquals(0.6, eval("normalize(vec2(3, 4)).x"), 1e-9);
		assertEquals(8.0, eval("exp2(3)"));
		assertEquals(0.5, eval("fract(-1.5)"));
		assertEquals(-1.0, eval("trunc(-1.5)"));
	}

	@Test
	void vectorsAndSwizzles() throws Exception {
		assertEquals(2.0, eval("vec3(1, 2, 3).y"));
		assertEquals(9.0, eval("(vec2(1, 2) * 3).y + vec3(4).z - 1"));
	}

	@Test
	void matrixElements() throws Exception {
		// Stored column by column; an element is named by column, then row.
		Expression.Scope scope = name -> name.equals("m") ? new Expression.Node(16) {
			@Override
			public double[] eval() {
				for (int i = 0; i < 16; i++) this.value[i] = i;
				return this.value;
			}
		} : null;
		assertEquals(5.0, Expression.parse("m.1.1", scope, new Expression.Clock()).eval()[0]);
		assertEquals(11.0, Expression.parse("1.0 * m.2.3 + 0", scope, new Expression.Clock()).eval()[0]);
		assertEquals(0.5 / Math.atan(0.25), Expression.parse("1.0 / atan(1.0 / m.1.0) * 0.5", scope, new Expression.Clock()).eval()[0], 1.0e-9);
		// a column on its own is a vector
		assertEquals(4, Expression.parse("m.3", scope, new Expression.Clock()).size);
		assertEquals(13.0, Expression.parse("m.3.y", scope, new Expression.Clock()).eval()[0]);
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

		// the times are tenths of the seconds in which the distance to the input halves
		assertEquals(0.0, node.eval()[0]);
		target[0] = 1.0;
		clock.deltaSeconds = 0.2;
		assertEquals(0.5, node.eval()[0], 1e-6);
		target[0] = 0.0;
		clock.deltaSeconds = 0.8;
		assertEquals(0.125, node.eval()[0], 1e-6);
	}

	@Test
	void smoothTakesAnIdOnlyAsAPlainNumber() throws Exception {
		Expression.Clock clock = new Expression.Clock();
		double[] target = {3.0};
		Expression.Scope scope = name -> name.equals("x") ? new Expression.Node(1) {
			@Override
			public double[] eval() {
				this.value[0] = target[0];
				return this.value;
			}
		} : null;

		// value, fade up, fade down: the value is what is followed, not the 60
		Expression.Node threeValues = Expression.parse("smooth(if(x > 1, x, 0.0), 60.0, 30.0)", scope, clock);
		assertEquals(3.0, threeValues.eval()[0]);
		// id, value, fade
		Expression.Node withId = Expression.parse("smooth(11, x * 2, 10)", scope, clock);
		assertEquals(6.0, withId.eval()[0]);
		// value, fade
		Expression.Node twoValues = Expression.parse("smooth(x, 5)", scope, clock);
		assertEquals(3.0, twoValues.eval()[0]);

		target[0] = 5.0;
		clock.deltaSeconds = 1.0;
		assertEquals(5.0 - 2.0 * Math.pow(0.5, 1.0 / 6.0), threeValues.eval()[0], 1e-6);
		assertEquals(10.0 - 4.0 * 0.5, withId.eval()[0], 1e-6);
		assertEquals(5.0 - 2.0 * 0.25, twoValues.eval()[0], 1e-6);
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
