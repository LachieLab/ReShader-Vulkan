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

// A filmic curve: near-linear in the mid tones, rolling off smoothly towards white.
vec3 filmic(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;

#ifdef BLOOM
    // The bloom sits in a quarter-size corner of colortex2 that ends on a whole pixel.
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 uv = clamp(texCoord * 0.25, 0.5 / size, (floor(size * 0.25) - 0.5) / size);
    color += texture2D(colortex2, uv).rgb * 0.32 * BLOOM_STRENGTH;
#endif

    color = filmic(color * 0.5 * EXPOSURE);
    color = pow(color, vec3(1.0 / 2.2));

    color = mix(vec3(luma(color)), color, SATURATION);
    color = (color - 0.5) * CONTRAST + 0.5;

    vec2 centre = texCoord - 0.5;
    color *= 1.0 - VIGNETTE * dot(centre, centre) * 1.6;

    // A little noise keeps smooth gradients from showing bands.
    color += (pixelNoise(gl_FragCoord.xy) - 0.5) / 255.0;

    gl_FragData[0] = vec4(clamp(color, 0.0, 1.0), 1.0);
}
