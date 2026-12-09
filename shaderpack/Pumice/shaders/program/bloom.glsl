/*
    Pumice - bloom

    The glow of bright things is built in a quarter-size corner of colortex2 in three steps:
    BLOOM_GATHER collects what is bright enough, BLOOM_BLUR_X and BLOOM_BLUR_Y spread it out.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform sampler2D colortex2;
uniform float viewWidth;
uniform float viewHeight;

const float TILE = 0.25;

void main() {
    vec2 pixel = 1.0 / vec2(viewWidth, viewHeight);
    vec3 result = vec3(0.0);

    if (texCoord.x < TILE + pixel.x && texCoord.y < TILE + pixel.y) {
#ifdef BLOOM_GATHER
        // Four taps between texels average the sixteen pixels behind this one.
        vec2 uv = texCoord / TILE;
        vec3 sum = texture2D(colortex0, uv + pixel * vec2(-1.0, -1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2( 1.0, -1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2(-1.0,  1.0)).rgb
                 + texture2D(colortex0, uv + pixel * vec2( 1.0,  1.0)).rgb;
        sum = min(sum * 0.25, vec3(24.0));
        float brightness = luma(sum);
        result = sum * clamp((brightness - 1.6) / max(brightness, 1.0e-4), 0.0, 1.0);
#else
        // A wide bell curve from seven taps; each off-centre tap reads two texels at once.
    #ifdef BLOOM_BLUR_X
        vec2 step = vec2(pixel.x, 0.0);
    #else
        vec2 step = vec2(0.0, pixel.y);
    #endif
        vec2 low = pixel * 0.5;
        vec2 high = vec2(TILE) - pixel * 0.5;
        result = texture2D(colortex2, clamp(texCoord, low, high)).rgb * 0.1964826;
        result += (texture2D(colortex2, clamp(texCoord + step * 1.4117647, low, high)).rgb
                 + texture2D(colortex2, clamp(texCoord - step * 1.4117647, low, high)).rgb) * 0.2969069;
        result += (texture2D(colortex2, clamp(texCoord + step * 3.2941176, low, high)).rgb
                 + texture2D(colortex2, clamp(texCoord - step * 3.2941176, low, high)).rgb) * 0.0944704;
        result += (texture2D(colortex2, clamp(texCoord + step * 5.1764706, low, high)).rgb
                 + texture2D(colortex2, clamp(texCoord - step * 5.1764706, low, high)).rgb) * 0.0103814;
#endif
    }

    gl_FragData[0] = vec4(result, 1.0);
}
