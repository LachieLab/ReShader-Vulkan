/*
    Pumice - tone mapping

    Brings the scene's open-ended brightness into what a display can show, adds the bloom and
    applies the image settings.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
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

#include "/lib/sky.glsl"

// A gentle curve: dark tones are lifted and mid tones kept apart less than a filmic curve does,
// so the texels of a texture stand out less from one another. The very darkest tones are held
// down (TOE), so that night stays night; brightness of WHITE and above is white.
const float WHITE = 3.2;
const float TOE = 0.01;

vec3 gentle(vec3 x) {
    x = x * x / (x + TOE);
    return clamp(x * (1.0 + x / (WHITE * WHITE)) / (1.0 + x), 0.0, 1.0);
}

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

#ifdef BLOOM
    // The bloom sits in a quarter-size corner of colortex2 that ends on a whole pixel.
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 uv = clamp(texCoord * 0.25, 0.5 / size, (floor(size * 0.25) - 0.5) / size);
    color += texture2D(colortex2, uv).rgb * 0.32 * BLOOM_AMOUNT;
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
