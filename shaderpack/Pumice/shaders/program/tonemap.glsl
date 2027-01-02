/*
    Pumice - tone mapping

    Brings the scene's open-ended brightness into what a display can show, adds the bloom and
    applies the image settings.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2;
uniform float viewWidth;
uniform float viewHeight;
uniform sampler2D depthtex0;
uniform sampler2D depthtex1;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelViewInverse;
uniform vec3 sunPosition;
uniform float pumiceRainFog;
uniform int isEyeInWater;
uniform int hasSkylight;
uniform ivec2 eyeBrightnessSmooth;
uniform sampler2D colortex7;
uniform vec3 cameraPosition;
uniform float cloudTime;
uniform float cloudHeight;
uniform float reshaderClouds;

#include "/lib/sky.glsl"
#include "/lib/glow.glsl"
#include "/lib/clouds.glsl"

// A gentle curve: dark tones are lifted and mid tones kept apart less than a filmic curve does,
// so the texels of a texture stand out less from one another. The very darkest tones are held
// down (TOE), so that night stays night; brightness of WHITE and above is white.
const float WHITE = 3.2;
const float TOE = 0.01;

vec3 gentle(vec3 x) {
    x = x * x / (x + TOE);
    return clamp(x * (1.0 + x / (WHITE * WHITE)) / (1.0 + x), 0.0, 1.0);
}

// The glow around lights, close about them and faint: the share of each of its three sizes, how soon it levels off (much lower and big lights
// turn into flat discs of fog), and how much of it lights up what is there or hangs in the air.
const float GLOW_CORE = 2.0;
const float GLOW_NEAR = 0.5;
const float GLOW_FAR = 0.15;
const float GLOW_KNEE = 0.5;
const float GLOW_CAST = 1.0;
const float GLOW_HAZE = 0.36;

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;

#ifdef FOG
    // The game draws its clouds with a shader of its own, after the solid world, so the fog of rain does not reach
    // them. What was drawn that late and has nothing but the sky behind it goes into the fog here.
    if (pumiceRainFog > 0.0 && isEyeInWater == 0 && texture2D(depthtex1, texCoord).r >= 1.0) {
        float depth = texture2D(depthtex0, texCoord).r;
        if (depth < 1.0) {
            vec4 position = gbufferProjectionInverse * vec4(vec3(texCoord, depth) * 2.0 - 1.0, 1.0);
            vec3 away = mat3(gbufferModelViewInverse) * (position.xyz / position.w);
            float dist = length(away);
            color = mix(skyGradient(away / dist), color, exp(-dist * pumiceRainFog * FOG_DENSITY));
        }
    }
#endif

#if !defined NETHER && !defined END
    // Seen from above, clouds hide the water below them, which is drawn after them.
    if (reshaderClouds > 0.5 && hasSkylight == 1 && isEyeInWater == 0 && cameraPosition.y > cloudHeight) {
        float depth = texture2D(depthtex0, texCoord).r;
        if (depth < texture2D(depthtex1, texCoord).r) {
            vec4 position = gbufferProjectionInverse * vec4(vec3(texCoord, depth) * 2.0 - 1.0, 1.0);
            vec3 away = mat3(gbufferModelViewInverse) * (position.xyz / position.w);
            float dist = length(away);
            vec4 cloud = cloudsAt(away / dist, dist);
            color = mix(color, cloud.rgb, cloud.a);
        }
    }
#endif

#ifdef BLOOM
    // The bloom sits in a quarter-size corner of colortex2 that ends on a whole pixel.
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 uv = clamp(texCoord * 0.25, 0.5 / size, (floor(size * 0.25) - 0.5) / size);
    color += texture2D(colortex2, uv).rgb * 0.16 * BLOOM_AMOUNT;

    ivec2 whole = ivec2(size);
    vec3 glow = glowAt(texCoord, 3, whole) * GLOW_CORE + glowAt(texCoord, 1, whole) * GLOW_NEAR + glowAt(texCoord, 2, whole) * GLOW_FAR;
    // Many lights or a lake of lava do not add up without end.
    glow *= BLOOM_AMOUNT;
    glow /= 1.0 + max(glow.r, max(glow.g, glow.b)) * GLOW_KNEE;
    // By day, out in the open, the eye hardly sees it.
    if (hasSkylight == 1) glow *= 1.0 - 0.8 * smoothstep(-0.1, 0.2, pumiceSunHeight) * float(eyeBrightnessSmooth.y) / 240.0;
    // Partly a haze in the air, partly light on what is there.
    // Lava is lit from within already; more light on it would only bleach it.
    float lights = abs(texture2D(colortex1, texCoord).b - MAT_LAVA) < 0.05 ? 0.2 * GLOW_CAST : GLOW_CAST;
    color = color * (1.0 + glow * lights) + glow * GLOW_HAZE;
#endif

    color = gentle(color * EXPOSURE);
    color = pow(color, vec3(1.0 / 2.2));

    color = mix(vec3(luma(color)), color, SATURATION);
    color = (color - 0.5) * CONTRAST + 0.5;

    vec2 centre = texCoord - 0.5;
    color *= 1.0 - VIGNETTE * dot(centre, centre) * 1.6;

    // A little noise keeps smooth gradients from showing bands.
    color += (pixelNoise(gl_FragCoord.xy) - 0.5) / 255.0;

    gl_FragData[0] = vec4(clamp(color, 0.0, 1.0), 1.0);
}
