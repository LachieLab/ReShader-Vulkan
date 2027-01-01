package dev.reshader;

import dev.reshader.glsl.ClipSpace;
import dev.reshader.glsl.ShaderTranslator;
import dev.reshader.glsl.ShadercTool;
import dev.reshader.glsl.adapter.FullscreenAdapter;
import dev.reshader.glsl.adapter.HostAdapter;
import dev.reshader.glsl.adapter.ScoriaAdapter;
import dev.reshader.uniform.BuiltinUniforms;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pack code that is fine as OpenGL GLSL and needs care on the way to Vulkan's. */
class ShaderTranslatorTest {
	private static final String FULLSCREEN_VERTEX = """
		#version 330 compatibility
		out vec2 uv;
		void main() {
			gl_Position = ftransform();
			uv = gl_MultiTexCoord0.xy;
		}
		""";

	private static ShaderTranslator.Result translate(String program, String vertex, String fragment) {
		boolean fullscreen = program.startsWith("composite");
		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = program;
		options.adapter = fullscreen ? FullscreenAdapter.INSTANCE : PackCompileHarness.adapterFor(program);
		options.hasHostTextures = !fullscreen;
		int[] buffers = options.drawBuffers;
		options.attachmentLocation = buffer -> {
			for (int i = 0; i < buffers.length; i++) {
				if (buffers[i] == buffer) return i;
			}
			return -1;
		};

		ShaderTranslator.Result result = ShaderTranslator.translate(vertex, fragment, options);
		assertNull(ShadercTool.validate(program + ".vsh", result.vertex, false), result.vertex);
		assertNull(ShadercTool.validate(program + ".fsh", result.fragment, true), result.fragment);
		return result;
	}

	@Test
	void matrixVaryingsTakeALocationPerColumn() {
		translate("composite", """
			#version 330 compatibility
			out vec2 uv;
			flat out mat2x3 lights;
			out mat3 basis[2];
			flat out vec3 after;
			void main() {
				gl_Position = ftransform();
				uv = gl_MultiTexCoord0.xy;
				lights = mat2x3(1.0);
				basis[0] = mat3(1.0);
				basis[1] = mat3(2.0);
				after = vec3(1.0);
			}
			""", """
			#version 330 compatibility
			in vec2 uv;
			flat in mat2x3 lights;
			in mat3 basis[2];
			flat in vec3 after;
			void main() {
				gl_FragData[0] = vec4(lights[1] + basis[1][2] + after, uv.x);
			}
			""");
	}

	@Test
	void varyingsOfAStructTypeTravelMemberByMember() {
		String struct = """
			struct Clouds {
				vec3 colour;
				float density[2];
				mat2 turn;
			};
			""";
		ShaderTranslator.Result result = translate("composite", """
			#version 400 compatibility
			out vec2 uv;
			""" + struct + """
			flat out Clouds clouds;
			out vec3 after;
			void main() {
				gl_Position = ftransform();
				uv = gl_MultiTexCoord0.xy;
				clouds.colour = vec3(1.0);
				clouds.density[0] = clouds.density[1] = 0.5;
				clouds.turn = mat2(1.0);
				after = vec3(0.0);
			}
			""", """
			#version 400 compatibility
			in vec2 uv;
			""" + struct + """
			flat in Clouds clouds;
			in vec3 after;
			void main() {
				gl_FragData[0] = vec4(clouds.colour * clouds.density[1] + after, uv.x);
			}
			""");
		// the renderer takes no structs between the stages
		assertTrue(!result.vertex.contains("out Clouds") && !result.fragment.contains("in Clouds"), result.vertex);
		assertTrue(result.vertex.contains("rs_sv_clouds_density = clouds.density;"), result.vertex);
		assertTrue(result.fragment.contains("clouds.turn = rs_sv_clouds_turn;"), result.fragment);
	}

	@Test
	void namesVulkanReservesStayUsable() {
		translate("composite", FULLSCREEN_VERTEX, """
			#version 400 compatibility
			uniform sampler2D colortex0;
			in vec2 uv;
			vec4 bicubic(sampler2D sampler, vec2 coord) {
				return texture(sampler, coord);
			}
			void main() {
				gl_FragData[0] = bicubic(colortex0, uv);
			}
			""");
	}

	@Test
	void packNamesDoNotClashWithTheGamesInputs() {
		translate("gbuffers_terrain", """
			#version 330 compatibility
			out vec3 Normal;
			out vec4 Color;
			out vec2 UV0;
			void main() {
				gl_Position = ftransform();
				Normal = gl_NormalMatrix * gl_Normal;
				Color = gl_Color;
				UV0 = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
			}
			""", """
			#version 330 compatibility
			uniform sampler2D gtexture;
			in vec3 Normal;
			in vec4 Color;
			in vec2 UV0;
			void main() {
				gl_FragData[0] = texture(gtexture, UV0) * Color * max(Normal.y, 0.2);
			}
			""");
	}

	@Test
	void packsMayDefineFunctionsTheLanguageHas() {
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			in vec2 uv;
			float tanh(float x) {
				float e = exp(2.0 * x);
				return (e - 1.0) / (e + 1.0);
			}
			float fma(float a, float b, float c) { return a * b + c; }
			// an overload the language does not have is no redefinition
			float max(float a, float b, float c) { return max(a, max(b, c)); }
			void main() {
				gl_FragData[0] = vec4(tanh(uv.x), fma(uv.x, uv.y, 1.0), max(uv.x, uv.y, 0.5), 1.0);
			}
			""");
		assertTrue(result.fragment.contains("rs_fn_tanh"), result.fragment);
		assertTrue(result.fragment.contains("rs_fn_fma"), result.fragment);
		assertTrue(!result.fragment.contains("rs_fn_max"), result.fragment);
	}

	@Test
	void texturesOfThreeDimensionsAreReadFromAtlases() {
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 400 compatibility
			uniform sampler3D colortex6;
			uniform sampler3D depthtex2, noisetex;
			uniform sampler2D colortex0;
			in vec2 uv;
			float density(sampler3D tex, vec3 p);
			vec4 blur(sampler2D tex, vec2 p) { return texture(tex, p) + textureLod(tex, p, 1.0); }
			float density(in sampler3D tex, vec3 p) {
				return texture(tex, p).r + textureLod(tex, p * 2.0, 0.0).r + texelFetch(tex, ivec3(1, 2, 3), 0).r;
			}
			void main() {
				vec3 p = vec3(uv, 0.5);
				vec3 size = vec3(textureSize(colortex6, 0));
				gl_FragData[0] = blur(colortex0, uv) + texture(colortex6, p) * density(depthtex2, p * size) + texture3D(noisetex, p);
			}
			""");
		assertTrue(result.volumeSamplers.contains("rs_v3_colortex6") && result.volumeSamplers.contains("rs_v3_depthtex2"), result.volumeSamplers.toString());
		assertTrue(result.samplers.containsKey("rs_v3_colortex6") && result.samplers.containsKey("colortex0"), result.samplers.toString());
		assertTrue(result.fragment.contains("density(rs_v3_depthtex2, rs_vol_depthtex2,"), result.fragment);
		assertTrue(result.fragment.contains("rs_texture3D(tex, rs_vol_tex, p)"), result.fragment);
		// a sampler of two dimensions that shares a name with a parameter elsewhere is left alone
		assertTrue(result.fragment.contains("texture(tex, p) + textureLod(tex, p, 1.0)"), result.fragment);
		assertTrue(!result.fragment.contains("sampler3D"), result.fragment);
	}

	@Test
	void texturesOfOneDimensionAreReadFromOnesATexelHigh() {
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			uniform sampler1D colortex5, gaux3;
			uniform sampler2D colortex0;
			in vec2 uv;
			vec4 ramp(sampler1D lut, float x) { return texture(lut, x) + texelFetch(lut, int(x * float(textureSize(lut, 0))), 0); }
			vec4 plain(sampler2D lut, vec2 p) { return texture(lut, p); }
			void main() {
				gl_FragData[0] = plain(colortex0, uv) + ramp(colortex5, uv.x) + texture1D(gaux3, uv.y) + textureLod(colortex5, uv.x, 0.0);
			}
			""");
		assertTrue(result.samplers.containsKey("colortex5") && result.samplers.containsKey("colortex0"), result.samplers.toString());
		assertTrue(result.fragment.contains("rs_texture1D(lut, x) + rs_texelFetch1D(lut, int(x * float(rs_textureSize1D(lut, 0))), 0)"), result.fragment);
		assertTrue(result.fragment.contains("rs_textureLod1D(colortex5, uv.x, 0.0)"), result.fragment);
		// a sampler of two dimensions that shares a name with a parameter elsewhere is left alone
		assertTrue(result.fragment.contains("return texture(lut, p);"), result.fragment);
		assertTrue(!result.fragment.contains("sampler1D") && !result.fragment.contains("texture1D(gaux3"), result.fragment);
	}

	@Test
	void theFadeOfNewChunksComesFromWhateverDrawsTheTerrain() {
		String vertex = """
			#version 330 compatibility
			flat out float chunkFade;
			void main() {
				gl_Position = ftransform();
				chunkFade = mc_chunkFade < 0.0 ? 1.0 : mc_chunkFade;
			}
			""";
		String fragment = """
			#version 330 compatibility
			flat in float chunkFade;
			void main() {
				gl_FragData[0] = vec4(chunkFade);
			}
			""";
		ShaderTranslator.Result game = translate("gbuffers_terrain", vertex, fragment);
		assertTrue(game.vertex.contains("rs_mc_chunkFade = ChunkVisibility;"), game.vertex);

		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = "gbuffers_terrain";
		options.adapter = PackCompileHarness.adapterFor("gbuffers_terrain", true);
		options.hasHostTextures = true;
		options.attachmentLocation = buffer -> buffer == 0 ? 0 : -1;
		ShaderTranslator.Result sodium = ShaderTranslator.translate(vertex, fragment, options);
		assertNull(ShadercTool.validate("gbuffers_terrain.vsh", sodium.vertex, false), sodium.vertex);
		assertTrue(sodium.vertex.contains("uniform isamplerBuffer u_SectionTimeInfo;"), sodium.vertex);
		assertTrue(sodium.vertex.contains("float(u_CurrentTime - rs_appeared) * u_FadePeriodInv"), sodium.vertex);

		// whatever is not terrain says so with less than nought, as packs expect of it
		ShaderTranslator.Result entities = translate("gbuffers_entities", vertex, fragment);
		assertTrue(entities.vertex.contains("rs_mc_chunkFade = -1.0;"), entities.vertex);

		// a program that never asks is spared the buffer
		ShaderTranslator.Result plain = ShaderTranslator.translate(vertex.replace("mc_chunkFade", "1.0"), fragment, options);
		assertTrue(!plain.vertex.contains("u_SectionTimeInfo"), plain.vertex);
	}

	@Test
	void comparingShadowSamplersGoByNamesOfTheirOwn() {
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			uniform sampler2DShadow shadowtex0HW, shadowtex1HW;
			uniform sampler2D shadowtex0;
			in vec2 uv;
			void main() {
				float lit = texture(shadowtex0HW, vec3(uv, 0.5)) * texture(shadowtex1HW, vec3(uv, 0.5));
				gl_FragData[0] = vec4(lit, texture(shadowtex0, uv).r, 0.0, 1.0);
			}
			""");
		assertTrue(result.samplers.keySet().containsAll(java.util.List.of("shadowtex0HW", "shadowtex1HW", "shadowtex0")), result.samplers.toString());
		assertTrue(result.fragment.contains("texture(shadowtex0, uv).r"), result.fragment);
		assertTrue(!result.fragment.contains("texture(shadowtex0HW") && !result.fragment.contains("sampler2DShadow"), result.fragment);
	}

	@Test
	void aParameterHidesAComparingSamplerOfTheSameName() {
		// One function compares through its parameter, the next reads a plain texture that goes by the same name.
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 130
			uniform sampler2DShadow shadowtex0;
			uniform sampler2D colortex1;
			in vec2 uv;
			float compared(sampler2DShadow shadowtex, vec3 p) { return shadow2D(shadowtex, p).x; }
			float plain(sampler2D shadowtex, vec2 p) { return texture2D(shadowtex, p).x; }
			float hidden(sampler2D shadowtex0, vec2 p) { return texture2D(shadowtex0, p).x; }
			void main() {
				gl_FragData[0] = vec4(compared(shadowtex0, vec3(uv, 0.5)), plain(colortex1, uv), hidden(colortex1, uv), shadow2D(shadowtex0, vec3(uv, 0.5)).x);
			}
			""");
		assertTrue(result.fragment.contains("float plain(sampler2D shadowtex, vec2 p) { return texture(shadowtex, p).x; }"), result.fragment);
		assertTrue(result.fragment.contains("float hidden(sampler2D shadowtex0, vec2 p) { return texture(shadowtex0, p).x; }"), result.fragment);
		assertTrue(result.fragment.contains("float compared(sampler2D shadowtex, vec3 p) { return rs_shadow2D(shadowtex, p).x; }"), result.fragment);
		assertTrue(result.fragment.contains("rs_shadow2D(shadowtex0, vec3(uv, 0.5)).x"), result.fragment);
	}

	@Test
	void aFunctionForComparingAndOneForPlainSamplersStayApart() {
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 130
			uniform sampler2DShadow shadowtex0;
			uniform sampler2D colortex1;
			in vec2 uv;
			float lookup(sampler2D tex, vec3 p) { return step(p.z, texture2D(tex, p.xy).x); }
			float lookup(sampler2DShadow tex, vec3 p) { return shadow2D(tex, p).x; }
			float soft(sampler2DShadow tex, vec3 p) { return 0.5 * (lookup(tex, p) + lookup(tex, p + vec3(0.001))); }
			void main() {
				gl_FragData[0] = vec4(lookup(shadowtex0, vec3(uv, 0.5)), lookup(colortex1, vec3(uv, 0.5)), soft(shadowtex0, vec3(uv, 0.5)), 1.0);
			}
			""");
		assertTrue(result.fragment.contains("float lookup_rs_compared(sampler2D tex, vec3 p) { return rs_shadow2D(tex, p).x; }"), result.fragment);
		assertTrue(result.fragment.contains("lookup_rs_compared(shadowtex0, vec3(uv, 0.5)), lookup(colortex1, vec3(uv, 0.5))"), result.fragment);
		assertTrue(result.fragment.contains("0.5 * (lookup_rs_compared(tex, p) + lookup_rs_compared(tex, p + vec3(0.001)))"), result.fragment);
	}

	@Test
	void functionsWrittenOutForOlderVersionsKeepToThemselves() {
		// Both are part of the language by now, and a pack's own may not stand next to them under the same name.
		// The semicolon after the first function is what a macro leaves behind that wrote the function out.
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 140
			uniform sampler2D colortex0;
			in vec2 uv;
			float twice(float x) { return x * 2.0; };
			uint packSnorm4x8(vec4 x) { return uint(x.x * 127.0); }
			int textureQueryLevels(sampler2D s) { return 1; }
			void main() {
				gl_FragData[0] = vec4(float(packSnorm4x8(texture(colortex0, uv))) + float(textureQueryLevels(colortex0)) + twice(uv.x));
			}
			""");
		assertTrue(result.fragment.contains("rs_fn_packSnorm4x8(texture(colortex0, uv))"), result.fragment);
		assertTrue(result.fragment.contains("rs_fn_textureQueryLevels(colortex0)"), result.fragment);
	}

	@Test
	void aTexelOffsetWorkedOutWhileDrawingMovesTheCoordinate() {
		// Only a constant may stand as a texel offset; one that is worked out has to go into the coordinate.
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			uniform sampler2D colortex0;
			in vec2 uv;
			float lum(ivec2 offset) { return textureLodOffset(colortex0, uv, 0.0, offset).r; }
			void main() {
				ivec2 step = ivec2(uv.x > 0.5 ? 1 : -1, 0);
				vec4 beside = textureOffset(colortex0, uv, step) + texelFetchOffset(colortex0, ivec2(gl_FragCoord.xy), 0, step * 2);
				vec4 still = textureOffset(colortex0, uv, ivec2(0, 1)) + textureLodOffset(colortex0, uv, 0.0, ivec2(-1, 0));
				gl_FragData[0] = beside + still + lum(step);
			}
			""");
		assertTrue(result.fragment.contains("rs_textureLodOffset(colortex0, uv, 0.0, offset)"), result.fragment);
		assertTrue(result.fragment.contains("rs_textureOffset(colortex0, uv, step)"), result.fragment);
		assertTrue(result.fragment.contains("rs_texelFetchOffset(colortex0, ivec2(rs_FragCoord.xy), 0, step * 2)"), result.fragment);
		assertTrue(result.fragment.contains(" textureOffset(colortex0, uv, ivec2(0, 1))"), result.fragment);
		assertTrue(result.fragment.contains(" textureLodOffset(colortex0, uv, 0.0, ivec2(-1, 0))"), result.fragment);
	}

	@Test
	void aVariableCalledLikeASamplerKeepsItsName() {
		// Two samplers of the pack can end up reading the same texture. A variable called like one of them
		// must not follow it there, or it would stand in front of the other one as well.
		// Lines are drawn without a texture and without the light map, and read a white texture for both.
		ShaderTranslator.Result result = translate("gbuffers_line", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			uniform sampler2D gtexture;
			uniform sampler2D lightmap;
			uniform sampler2D tex;
			in vec2 uv;
			vec4 read(sampler2D tex, vec2 at) { return texture(tex, at) * texture(lightmap, at); }
			vec3 first = texture(gtexture, uv).rgb;
			void main() {
				vec3 lightmap = vec3(0.7, 0.7, 1.0);
				vec4 albedo = texture(gtexture, uv);
				{
					vec4 tex = texture(tex, uv);
					albedo += tex;
				}
				gl_FragData[0] = albedo * vec4(lightmap + first, 1.0) + read(gtexture, uv) + texture(tex, uv);
			}
			""");
		assertTrue(result.fragment.contains("vec3 lightmap = vec3(0.7, 0.7, 1.0);"), result.fragment);
		assertTrue(result.fragment.contains("vec4 tex = texture(rs_white, uv);"), result.fragment);
		assertTrue(result.fragment.contains("albedo += tex;"), result.fragment);
		assertTrue(result.fragment.contains("read(rs_white, uv) + texture(rs_white, uv)"), result.fragment);
		assertTrue(result.fragment.contains("return texture(tex, at) * texture(rs_white, at);"), result.fragment);
	}

	@Test
	void theFirstTextureOfAFullscreenProgramIsTheFirstColourBuffer() {
		// Nothing of the world is drawn there, and what packs call tex or gtexture is colortex0.
		ShaderTranslator.Result result = translate("composite", FULLSCREEN_VERTEX, """
			#version 330 compatibility
			uniform sampler2D tex;
			uniform sampler2D gtexture;
			in vec2 uv;
			void main() {
				gl_FragData[0] = texelFetch(tex, ivec2(gl_FragCoord.xy), 0) + texture(gtexture, uv);
			}
			""");
		assertTrue(result.fragment.contains("texelFetch(colortex0, ivec2(rs_FragCoord.xy), 0) + texture(colortex0, uv)"), result.fragment);
		assertTrue(result.samplers.containsKey("colortex0"), result.samplers.toString());
	}

	@Test
	void shadowSamplersCanBeGathered() {
		translate("composite", FULLSCREEN_VERTEX, """
			#version 400 compatibility
			uniform sampler2DShadow shadowtex1;
			in vec2 uv;
			void main() {
				vec4 lit = textureGather(shadowtex1, uv, 0.5);
				gl_FragData[0] = vec4(dot(lit, vec4(0.25)) * texture(shadowtex1, vec3(uv, 0.5)));
			}
			""");
	}

	@Test
	void geometryReadsWhatItDrawsThroughTheNamesOfTheFirstBuffers() {
		String vertex = """
			#version 330 compatibility
			out vec2 uv;
			void main() {
				gl_Position = ftransform();
				uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
			}
			""";
		String fragment = """
			#version 330 compatibility
			uniform sampler2D gcolor;
			uniform sampler2D colortex5;
			in vec2 uv;
			void main() {
				gl_FragData[0] = texture(gcolor, uv) + texture(colortex5, uv);
			}
			""";

		ShaderTranslator.Result terrain = translate("gbuffers_terrain", vertex, fragment);
		assertTrue(!terrain.samplers.containsKey("colortex0"), terrain.samplers.toString());
		assertTrue(terrain.samplers.containsKey("colortex5"), terrain.samplers.toString());

		// A full-screen pass does read the buffer.
		ShaderTranslator.Result composite = translate("composite", FULLSCREEN_VERTEX, fragment);
		assertTrue(composite.samplers.containsKey("colortex0"), composite.samplers.toString());
	}

	/** OpenGL links a program only when a uniform block has the same members, names included, in both stages. */
	@Test
	void theFrameBlockIsTheSameInBothStages() {
		ShaderTranslator.Result result = translate("gbuffers_terrain", """
			#version 330 compatibility
			uniform float frameTimeCounter;
			uniform vec3 cameraPosition;
			out vec3 at;
			void main() {
				at = cameraPosition + frameTimeCounter;
				gl_Position = ftransform();
			}
			""", """
			#version 330 compatibility
			uniform vec3 sunPosition;
			uniform vec3 cameraPosition;
			in vec3 at;
			void main() {
				gl_FragData[0] = vec4(at - cameraPosition + sunPosition, 1.0);
			}
			""");
		assertEquals(frameBlock(result.vertex), frameBlock(result.fragment));
	}

	private static String frameBlock(String shader) {
		int start = shader.indexOf("uniform " + BuiltinUniforms.BLOCK_NAME + " {");
		assertTrue(start >= 0, shader);
		return shader.substring(start, shader.indexOf("};", start));
	}

	/** Without clip control, OpenGL's own clip space is what the game projects into, the near plane at 1. */
	@Test
	void clipSpaceWithoutClipControl() {
		for (boolean zeroToOne : new boolean[]{true, false}) {
			ClipSpace.setZeroToOne(zeroToOne);
			try {
				Matrix4f game = new Matrix4f().setPerspective(1.2f, 1.5f, 1000.0f, 0.05f, zeroToOne);
				Matrix4f gl = ClipSpace.toGl().mul(game, new Matrix4f());
				assertEquals(-1.0f, gl.transformProject(new Vector3f(0.0f, 0.0f, -0.05f)).z, 1.0e-3f);
				assertEquals(1.0f, gl.transformProject(new Vector3f(0.0f, 0.0f, -1000.0f)).z, 1.0e-3f);
				// The hand's depth as it is stored.
				float near = ClipSpace.handDepth().mul(game, new Matrix4f()).transformProject(new Vector3f(0.0f, 0.0f, -0.05f)).z;
				assertEquals(0.5625f, zeroToOne ? near : near * 0.5f + 0.5f, 1.0e-3f);
			} finally {
				ClipSpace.setZeroToOne(true);
			}
		}
	}

	/** What stands in for Scoria's own shader code, which is not part of this repository: the same names, next to nothing in them. */
	private static final ScoriaAdapter.Source DISTANT = new ScoriaAdapter.Source(
		List.of("vec2 scoria_place", "vec2 scoria_inPicture", "flat vec4 scoria_picture", "flat uint scoria_flags"),
		"""
			layout(location = 0) in uvec4 Position;
			layout(location = 1) in vec4 Color;
			vec3 scoria_position;
			ivec2 scoria_light;
			bool scoria_vertex() {
				scoria_place = vec2(Position.xy);
				scoria_inPicture = vec2(Position.zy);
				scoria_picture = Color;
				scoria_flags = Position.w;
				scoria_position = vec3(Position.xyz) + ModelOffset;
				scoria_light = ivec2(TextureMat[0].xy) + textureSize(Sampler0, 0) + textureSize(Sampler1, 0);
				return Position.w != 0u;
			}
			vec3 scoria_normal() { return vec3(0.0, 1.0, 0.0); }
			vec4 scoria_unshaded() { return Color; }
			""",
		"""
			void scoria_leaveToTheGame() { if (scoria_flags == 1u) discard; }
			vec4 scoria_texel() { return texture(Sampler0, scoria_place) * texelFetch(Sampler1, ivec2(0), 0); }
			""");

	/** The depth {@code ScoriaAdapter} works out from {@code w} alone is the projection's own, with the view swaying as well. */
	@Test
	void distantTerrainKeepsItsDepthWhileTheViewSways() {
		Matrix4f sway = new Matrix4f().translate(0.05f, -0.08f, 0.0f).rotateZ(0.02f).rotateX(0.03f);
		Matrix4f projection = ClipSpace.toGl().mul(new Matrix4f().setPerspective(1.2f, 1.5f, 6000.0f, 1.0f, true), new Matrix4f()).mul(sway);
		Vector4f depth = projection.getRow(2, new Vector4f()), away = projection.getRow(3, new Vector4f());
		float slope = (depth.x * away.x + depth.y * away.y + depth.z * away.z) / (away.x * away.x + away.y * away.y + away.z * away.z);
		for (float x : new float[]{-300.0f, 0.0f, 300.0f}) {
			Vector4f corner = projection.transform(new Vector4f(x, 60.0f, -500.0f, 1.0f));
			assertEquals(corner.z, slope * corner.w + depth.w - slope * away.w, 1.0e-3f);
		}
	}

	/** In a coarse shadow map the steps of a distant cliff shade each other in bands: its ground stays out and is shaded by Scoria, its leaves stay in. */
	@Test
	void distantGroundStaysOutOfACoarseShadowMap() {
		ScoriaAdapter.Source says = new ScoriaAdapter.Source(DISTANT.varyings(),
			DISTANT.vertex() + "int scoria_kind() { return 1; }\nfloat scoria_shade(vec3 toLight) { return 1.0; }\n", DISTANT.fragment());
		String leftOut = "if (scoria_kind() != 1) rs_unwanted = true;";
		for (boolean coarse : new boolean[]{false, true}) {
			HostAdapter.Config config = new HostAdapter.Config();
			config.shadowMap = true;
			config.coarseShadowMap = coarse;
			assertTrue(new ScoriaAdapter(config, says).vertexFunctions().contains("#define RS_COARSE_MAP " + (coarse ? 1 : 0)));
			assertTrue(!new ScoriaAdapter(config, says).vertexInit(java.util.Set.of()).contains(leftOut), "it is still drawn");
			config.shadow = true;
			assertEquals(coarse, new ScoriaAdapter(config, says).vertexInit(java.util.Set.of()).contains(leftOut));
			assertTrue(!new ScoriaAdapter(config, DISTANT).vertexInit(java.util.Set.of()).contains(leftOut), "an older Scoria does not say what leaves are");
		}
		assertTrue(map(1024, 128).coarse() && map(512, 128).coarse() && map(1024, 512).coarse());
		assertTrue(!map(4096, 256).coarse(), "Super Duper Vanilla on Ultra");
		assertTrue(!map(2048, 256).coarse() && !map(2048, 192).coarse(), "BSL, and Complementary and Pumice, as they come");
	}

	/** The light on the bed of distant water takes its colour from the water in the shadow map: its surface is turned to the light and must not be left out there, as the ground's is. */
	@Test
	void distantWaterIsWholeInTheShadowMap() {
		ScoriaAdapter.Source says = new ScoriaAdapter.Source(DISTANT.varyings(),
			DISTANT.vertex() + "int scoria_kind() { return 0; }\nfloat scoria_shade(vec3 toLight) { return 1.0; }\n", DISTANT.fragment());
		for (boolean water : new boolean[]{false, true}) {
			HostAdapter.Config config = new HostAdapter.Config();
			config.shadow = config.shadowMap = config.coarseShadowMap = true;
			if (water) config.waterId = 32000;
			String init = new ScoriaAdapter(config, says).vertexInit(java.util.Set.of());
			assertEquals(!water, init.contains("rs_unwanted = true"), init);
			assertEquals(water, init.contains("rs_mc_Entity = vec4(32000.0"), init);
		}
	}

	private static dev.reshader.render.ShadowSettings map(int resolution, int distance) {
		return new dev.reshader.render.ShadowSettings(java.util.Map.of("shadowMapResolution", "" + resolution, "shadowDistance", "" + distance));
	}

	/** BSL and Complementary ask the shadow map at the place they work out from {@code gl_FragCoord.z}: with Scoria's own depth it lies far outside. */
	@Test
	void distantTerrainGivesThePackTheGamesDepthOfAPixel() {
		Matrix4f game = new Matrix4f().setPerspective(1.2f, 1.5f, 0.05f, 896.0f);
		for (float away : new float[]{70.0f, 300.0f, 800.0f}) {
			float told = 0.5f - 0.5f * game.m22() + 0.5f * game.m32() * (1.0f / away);
			Vector3f place = game.invertPerspective(new Matrix4f()).transformProject(new Vector3f(0.0f, 0.0f, told * 2.0f - 1.0f));
			assertEquals(away, -place.z, away * 0.01f);
		}
		String depth = "rs_FragCoord.z = 0.5 - 0.5 * ";
		assertTrue(distantDepth("gl_FragCoord.z", false).contains(depth));
		assertTrue(!distantDepth("1.0", false).contains(depth), "only where the pack asks");
		assertTrue(!distantDepth("gl_FragCoord.z", true).contains(depth), "a shadow map has no perspective");
	}

	private static String distantDepth(String read, boolean shadow) {
		HostAdapter.Config config = new HostAdapter.Config();
		config.transform = HostAdapter.Transform.DYNAMIC;
		config.albedoSampler = "Sampler0";
		config.lightmapSampler = "Sampler2";
		config.scoria = true;
		config.shadow = shadow;
		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = shadow ? "shadow" : "gbuffers_terrain";
		options.shadowPass = shadow;
		options.adapter = new ScoriaAdapter(config, DISTANT);
		options.hasHostTextures = true;
		options.attachmentLocation = buffer -> buffer;
		ShaderTranslator.Result result = ShaderTranslator.translate("""
			#version 120
			void main() { gl_Position = ftransform(); }
			""", """
			#version 120
			void main() { gl_FragData[0] = vec4(%s); }
			""".formatted(read), options);
		// What stands in for Scoria here has not all that the shadow map asks of it.
		if (!shadow) assertNull(ShadercTool.validate("depth.fsh", result.fragment, true), result.fragment);
		return result.fragment;
	}

	@Test
	void distantTerrainGivesThePackItsOwnTexture() {
		HostAdapter.Config config = new HostAdapter.Config();
		config.transform = HostAdapter.Transform.DYNAMIC;
		config.albedoSampler = "Sampler0";
		config.lightmapSampler = "Sampler2";
		config.scoria = true;
		config.waterId = 8;
		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = "gbuffers_water";
		options.adapter = new ScoriaAdapter(config, DISTANT);
		options.hasHostTextures = true;
		options.attachmentLocation = buffer -> buffer;
		ShaderTranslator.Result result = ShaderTranslator.translate("""
			#version 120
			attribute vec4 mc_Entity;
			varying vec2 uv;
			varying vec4 tint;
			varying vec3 normal;
			varying float id;
			void main() {
				gl_Position = ftransform();
				uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
				tint = gl_Color;
				normal = gl_NormalMatrix * gl_Normal;
				id = mc_Entity.x;
			}
			""", """
			#version 120
			uniform sampler2D texture;
			uniform sampler2D lightmap;
			uniform vec4 entityColor;
			varying vec2 uv;
			varying vec4 tint;
			varying vec3 normal;
			varying float id;
			void main() {
				vec4 colour = texture2D(texture, uv + vec2(max(0.0, (id))), 0.0) * tint;
				gl_FragData[0] = colour * texture2D(lightmap, uv) + vec4(normal, 0.0) + entityColor;
			}
			""", options);
		assertNull(ShadercTool.validate("distant.vsh", result.vertex, false), result.vertex);
		assertNull(ShadercTool.validate("distant.fsh", result.fragment, true), result.fragment);
		assertTrue(result.vertex.contains("rs_mc_Entity = vec4(8.0"), result.vertex);
		assertTrue(result.fragment.contains("vec4 colour = scoria_texel() * tint"), result.fragment);
		assertTrue(result.fragment.contains("scoria_leaveToTheGame();"), result.fragment);
	}

	/** The second draw for the enchantment glint leaves out what the texture underneath cuts away. */
	@Test
	void glintStaysOffWhatTheItemsTextureCutsAway() {
		HostAdapter.Config config = new HostAdapter.Config();
		config.elements = java.util.Set.of("Position", "Color", "UV0", "UV1", "UV2", "Normal");
		config.albedoSampler = "GlintSampler";
		config.overlay = false;
		config.invariant = true;
		config.glintCutout = 0.1f;
		ShaderTranslator.Options options = new ShaderTranslator.Options();
		options.name = "gbuffers_armor_glint";
		options.adapter = new HostAdapter(config);
		options.hasHostTextures = true;
		options.attachmentLocation = buffer -> buffer;
		String vertex = """
			#version 120
			varying vec2 uv;
			void main() {
				gl_Position = ftransform();
				uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
			}
			""";
		String fragment = """
			#version 120
			uniform sampler2D gtexture;
			varying vec2 uv;
			void main() {
				gl_FragData[0] = texture2D(gtexture, uv);
			}
			""";
		ShaderTranslator.Result result = ShaderTranslator.translate(vertex, fragment, options);
		assertNull(ShadercTool.validate("glint.vsh", result.vertex, false), result.vertex);
		assertNull(ShadercTool.validate("glint.fsh", result.fragment, true), result.fragment);
		assertTrue(result.vertex.contains("rs_GlintBaseUV = UV0;"), result.vertex);
		assertTrue(result.fragment.contains("if (texture(Sampler0, rs_GlintBaseUV).a < 0.1) discard;"), result.fragment);
		assertTrue(result.fragment.contains("uniform sampler2D Sampler0;"), result.fragment);

		// Without a cut-out underneath there is nothing to leave out, and the texture is not asked for.
		config.glintCutout = 0.0f;
		options.adapter = new HostAdapter(config);
		result = ShaderTranslator.translate(vertex, fragment, options);
		assertTrue(!result.fragment.contains("rs_GlintBaseUV") && !result.fragment.contains("Sampler0"), result.fragment);
	}
}
