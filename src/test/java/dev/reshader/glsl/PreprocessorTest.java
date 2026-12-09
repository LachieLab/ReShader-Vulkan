package dev.reshader.glsl;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreprocessorTest {
	private static String run(String source) {
		return Preprocessor.run("test", source, Map.of(), 330);
	}

	/** The output without any white space, for comparing what was produced and not how it is laid out. */
	private static String tight(String source) {
		return run(source).replaceAll("\\s+", "");
	}

	@Test
	void replacesObjectAndFunctionMacros() {
		assertEquals("floata=((2+1)*(2+1));", tight("""
			#define A 2
			#define SQ(x) ((x)*(x))
			float a = SQ(A + 1);
			"""));
		assertEquals("vec3c=mix(a,b,0.5);", tight("""
			#define HALF 0.5
			#define BLEND(x, y) mix(x, y, HALF)
			vec3 c = BLEND(a, b);
			"""));
	}

	@Test
	void pastedNamesWorkInConditions() {
		// The way one popular pack selects per-dimension settings.
		String source = """
			#define _CONCAT(prefix, suffix) prefix##suffix
			#define CONCAT(prefix, suffix) _CONCAT(prefix, suffix)
			#define WORLD_PREFIX WORLD0
			#define WORLD0_LIGHT 1
			#define WORLD1_LIGHT 0
			#define W_SYM(suffix) CONCAT(WORLD_PREFIX, suffix)
			#define WORLD_LIGHT W_SYM(_LIGHT)
			#if WORLD_LIGHT == 1
			lit
			#else
			unlit
			#endif
			int a = WORLD_LIGHT;
			""";
		assertEquals("litinta=1;", tight(source));
		assertEquals("unlitinta=0;", tight(source.replace("WORLD_PREFIX WORLD0", "WORLD_PREFIX WORLD1")));
	}

	@Test
	void pastesTokens() {
		assertEquals("x1yxyAB5", tight("""
			#define CAT3(a, b, c) a##b##c
			#define CAT(a, b) a ## b
			#define A x
			CAT3(x, 1, y)
			CAT3(x,,y)
			#define NAME CAT(A, B)
			NAME
			#define AB 5
			NAME
			"""));
	}

	@Test
	void argumentsAreReplacedBeforeTheyAreInserted() {
		assertEquals("2+2;f(3)*2;", tight("""
			#define ID(x) x
			#define TWO 2
			ID(TWO) + ID(ID(TWO));
			#define f(x) f(x) * 2
			f(3);
			"""));
	}

	@Test
	void macrosDoNotReplaceThemselves() {
		assertEquals("intb=a+1;", tight("""
			#define a a + 1
			int b = a;
			"""));
		assertEquals("y+1+x+1", tight("""
			#define x y + 1
			#define y x
			y + x
			"""));
	}

	@Test
	void functionMacroNeedsParentheses() {
		assertEquals("floatnoise;floatn=sin(1.0);", tight("""
			#define noise(p) sin(p)
			float noise;
			float n = noise
				(1.0);
			"""));
	}

	@Test
	void callsMayRunOverSeveralLines() {
		String source = "#define ADD(a, b) (a + b)\nint x = ADD(1,\n\t2 /* two */\n);\nint y;\n";
		String result = run(source);
		assertEquals("intx=(1+2);inty;", result.replaceAll("\\s+", ""));
		assertEquals(lines(source), lines(result));
		assertEquals("int y;", result.split("\n", -1)[4]);
	}

	@Test
	void keepsEveryLineInPlace() {
		String source = """
			#define A 1 // one [0 1 2]
			/* #define B
			   over two lines */
			#define LONG A + \\
				2
			#ifdef B
			no
			#endif
			int a = LONG;
			""";
		String result = run(source);
		assertEquals(lines(source), lines(result));
		assertEquals("inta=1+2;", result.split("\n", -1)[8].replaceAll("\\s+", ""));
	}

	@Test
	void evaluatesConditions() {
		assertEquals("abdf", tight("""
			#define Q 2
			#define FLAG
			#if (3 << 2) == 12 && 7 / 2 == 3 && -1 < 0 && 5 % 3 == 2 && 0x10 == 16 && !0 && 010 == 8 && ~0 == -1
			a
			#endif
			#if Q == 1
			no
			#elif Q == 2
			b
			#elif Q == 2
			no
			#else
			no
			#endif
			#if defined FLAG && !defined(NOPE) && defined(Q)
			d
			#endif
			#if UNKNOWN_NAME || Q > 2 || 3u < 2U
			no
			#endif
			#ifndef NOPE
			f
			#endif
			"""));
	}

	@Test
	void skippedCodeIsNotLookedAt() {
		assertEquals("ok", tight("""
			#if 0
			#if this is ( not an expression
			#error never
			#endif
			#define ok broken
			#elif 1
			ok
			#elif this ) neither
			#else
			#error never
			#endif
			"""));
	}

	@Test
	void conditionsThatMakeNoSenseAreReadOnRegardless() {
		// As the loaders packs are written for read them: nought for whatever is missing.
		String empty = "#define ON\n#define ONE 1\n";
		assertEquals("no", tight(empty + "#if ON\nyes\n#else\nno\n#endif\n"));
		assertEquals("no", tight(empty + "#if defined ONE && ON\nyes\n#else\nno\n#endif\n"));
		assertEquals("no", tight(empty + "#if OTHER || ON\nyes\n#else\nno\n#endif\n"));
		assertEquals("yes", tight(empty + "#if ONE || ON\nyes\n#else\nno\n#endif\n"));
		assertEquals("yes", tight(empty + "#if !ON\nyes\n#else\nno\n#endif\n"));
		// a parenthesis left open, around something that is no condition at all
		assertEquals("no", tight("#if (in(biome, BIOME_SOUL_SAND_VALLEY)\nyes\n#else\nno\n#endif\n"));
		assertEquals("no", tight("#if\nyes\n#else\nno\n#endif\n"));
		// and what does make sense still counts
		assertEquals("yes", tight(empty + "#if (ONE + 1) * 2 == 4 && !defined OTHER\nyes\n#else\nno\n#endif\n"));
	}

	@Test
	void errorInLiveCodeFails() {
		TranslateException e = assertThrows(TranslateException.class, () -> run("int a;\n#ifndef X\n#error X is needed\n#endif\n"));
		assertTrue(e.getMessage().contains("test:3"), e.getMessage());
		assertTrue(e.getMessage().contains("X is needed"), e.getMessage());
	}

	@Test
	void undefAndRedefinition() {
		assertEquals("12A", tight("""
			#define A 1
			A
			#define A 2
			A
			#undef A
			A
			"""));
	}

	@Test
	void builtInNames() {
		assertEquals("3;330;", tight("\n\n__LINE__;\n__VERSION__;\n"));
	}

	@Test
	void predefinedMacros() {
		Map<String, String> defines = new LinkedHashMap<>();
		defines.put("MC_VERSION", "260300");
		defines.put("IS_IRIS", "");
		String result = Preprocessor.run("test", "#if defined IS_IRIS && MC_VERSION >= 11300\nint v = MC_VERSION;\n#endif\n", defines, 330);
		assertEquals("intv=260300;", result.replaceAll("\\s+", ""));
	}

	@Test
	void replacementsNeverMergeWithTheirSurroundings() {
		String result = run("""
			#define NEG -1
			#define PLUS +
			int a = -NEG;
			int b = c PLUS+ d;
			float e = 1.0f;
			#define f 3
			float g = 1.0f - 2.e-3f + v.f;
			""");
		assertFalse(result.contains("--"), result);
		assertFalse(result.contains("++"), result);
		assertTrue(result.contains("float e = 1.0f;"), result);
		assertTrue(result.replaceAll("\\s+", "").contains("floatg=1.0f-2.e-3f+v.3;"), result);
	}

	@Test
	void emptyAndMissingArguments() {
		assertEquals("7;[1];[]", tight("""
			#define SEVEN() 7
			#define BOX(a, b) [a b]
			SEVEN();
			BOX(, 1);
			BOX(,)
			"""));
		assertThrows(TranslateException.class, () -> run("#define TWO(a, b) a b\nTWO(1)\n"));
	}

	@Test
	void pragmasPassThrough() {
		String result = run("#version 120\n#extension GL_ARB_shader_texture_lod : enable\n#pragma optimize(on)\n#if 0\n#pragma no\n#endif\n");
		assertEquals("#pragma optimize(on)", result.trim());
	}

	private static int lines(String s) {
		return s.split("\n", -1).length;
	}
}
