/*
    Pumice - bloom

    The glow of bright things is built in a quarter-size corner of colortex2 in three steps:
    BLOOM_GATHER collects what is bright enough, BLOOM_BLUR_X and BLOOM_BLUR_Y spread it out.

    shaders.properties has these programs draw to that corner alone (scale.composite1 and so on).
    Where they are in the buffer is taken from the pixel itself, so the result is the same under a
    loader that draws them over the whole buffer instead.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex2;
uniform float viewWidth;
uniform float viewHeight;

const float TILE = 0.25;

void main() {
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 pixel = 1.0 / size;
    vec2 coord = gl_FragCoord.xy * pixel;
    // The corner ends on a whole pixel.
    vec2 tile = floor(size * TILE);
    vec3 result = vec3(0.0);

    if (gl_FragCoord.x < tile.x && gl_FragCoord.y < tile.y) {
#ifdef BLOOM_GATHER
        // Four taps between texels average the sixteen pixels behind this one.
        vec2 uv = coord / TILE;
        vec3 sum = texture2D(colortex0, uv + pixel * vec2(-1.0, -1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2( 1.0, -1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2(-1.0,  1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2( 1.0,  1.0)).rgb;
        sum = min(sum * 0.25, vec3(24.0));
        float brightness = luma(sum);
        result = sum * clamp((brightness - GLOW_THRESHOLD) / max(brightness, 1.0e-4), 0.0, 1.0);
#else
        // A wide bell curve from seven taps; each off-centre tap reads two texels at once.
    #ifdef BLOOM_BLUR_X
        vec2 step = vec2(pixel.x, 0.0);
    #else
        vec2 step = vec2(0.0, pixel.y);
    #endif
        vec2 low = pixel * 0.5;
        vec2 high = (tile - 0.5) * pixel;
        result = texture2D(colortex2, clamp(coord, low, high)).rgb * 0.1964826;
        result += (texture2D(colortex2, clamp(coord + step * 1.4117647, low, high)).rgb
                 + texture2D(colortex2, clamp(coord - step * 1.4117647, low, high)).rgb) * 0.2969069;
        result += (texture2D(colortex2, clamp(coord + step * 3.2941176, low, high)).rgb
                 + texture2D(colortex2, clamp(coord - step * 3.2941176, low, high)).rgb) * 0.0944704;
        result += (texture2D(colortex2, clamp(coord + step * 5.1764706, low, high)).rgb
                 + texture2D(colortex2, clamp(coord - step * 5.1764706, low, high)).rgb) * 0.0103814;
#endif
    }

    gl_FragData[0] = vec4(result, 1.0);
}
