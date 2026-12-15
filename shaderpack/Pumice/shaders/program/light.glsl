/*
    Pumice - coloured light

    Finds out what colour the lights in view have, so that the geometry programs of the next frame
    can light their surroundings in it. It is done on the screen, in a small corner of colortex4:

    LIGHT_GATHER   a quarter-size picture of the glowing texels in view, each as its plain colour
    LIGHT_SHRINK   the same at a sixteenth of the size
    LIGHT_SPREAD_X and LIGHT_SPREAD_Y spread every light far over that small picture

    What a spot ends up with is mostly the colour of the light nearest to it on the screen. A light
    that is out of view has no say: its surroundings are lit in the usual warm colour.

    shaders.properties has these programs draw to their corner alone (scale.deferred1 and so on).
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex4;
uniform float viewWidth;
uniform float viewHeight;

void main() {
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 pixel = 1.0 / size;
    vec3 result = vec3(0.0);

#ifdef LIGHT_GATHER
    vec2 tile = floor(size * 0.25);
    if (gl_FragCoord.x < tile.x && gl_FragCoord.y < tile.y) {
        // The sixteen pixels behind this one, each looked at by itself: a material does not blend.
        ivec2 base = ivec2(gl_FragCoord.xy) * 4;
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                ivec2 at = base + ivec2(x, y);
                if (abs(texelFetch(colortex1, at, 0).b - MAT_LIGHT) < 0.05) {
                    vec3 seen = texelFetch(colortex0, at, 0).rgb;
                    result += seen / max(max(seen.r, max(seen.g, seen.b)), 1.0e-4);
                }
            }
        }
        result *= LIGHT_SCALE / 16.0;
    }
#elif defined LIGHT_SHRINK
    vec2 tile = floor(size * LIGHT_TILE);
    if (gl_FragCoord.x < tile.x && gl_FragCoord.y < tile.y) {
        // Four taps between texels average the sixteen texels of the quarter-size picture.
        vec2 uv = gl_FragCoord.xy * pixel * 4.0;
        vec2 high = (floor(size * 0.25) - 0.5) * pixel;
        result = (texture2D(colortex4, min(uv + pixel * vec2(-1.0, -1.0), high)).rgb
                + texture2D(colortex4, min(uv + pixel * vec2( 1.0, -1.0), high)).rgb
                + texture2D(colortex4, min(uv + pixel * vec2(-1.0,  1.0), high)).rgb
                + texture2D(colortex4, min(uv + pixel * vec2( 1.0,  1.0), high)).rgb) * 0.25;
    }
#else
    vec2 tile = floor(size * LIGHT_TILE);
    if (gl_FragCoord.x < tile.x && gl_FragCoord.y < tile.y) {
        // A kernel with a long tail: a light counts for much nearby and still for something far off.
    #ifdef LIGHT_SPREAD_X
        int last = int(tile.x) - 1;
        int here = int(gl_FragCoord.x);
    #else
        int last = int(tile.y) - 1;
        int here = int(gl_FragCoord.y);
    #endif
        // Over the whole row or column, so that no edge shows where a light's reach would end.
        float total = 0.0;
        for (int i = 0; i <= last; i++) {
            float d = float(i - here) / LIGHT_REACH;
            float weight = 1.0 / (1.0 + d * d);
            total += weight;
            ivec2 at = ivec2(gl_FragCoord.xy);
    #ifdef LIGHT_SPREAD_X
            at.x = i;
    #else
            at.y = i;
    #endif
            result += texelFetch(colortex4, at, 0).rgb * weight;
        }
        result /= total;
    }
#endif

    gl_FragData[0] = vec4(result, 1.0);
}
