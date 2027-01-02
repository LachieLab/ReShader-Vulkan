/*
    Pumice - bloom

    The glow of bright things is built in a quarter-size corner of colortex2 in three steps:
    BLOOM_GATHER collects what is bright enough, BLOOM_BLUR_X and BLOOM_BLUR_Y spread it out.

    The same three programs make the wider glow around light blocks, in tiles beside that corner (lib/glow.glsl).

    shaders.properties has these programs draw to that part alone (scale.composite1 and so on).
    Where they are in the buffer is taken from the pixel itself, so the result is the same under a
    loader that draws them over the whole buffer instead.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex2;
uniform float viewWidth;
uniform float viewHeight;
#ifdef BLOOM_GATHER
uniform sampler2D colortex1;
#endif

const float TILE = 0.25;

#include "/lib/glow.glsl"

#ifdef BLOOM_GATHER
// The light of the light blocks behind an eighth-size pixel, in the colour the light is known by.
vec3 gatherLights(ivec2 texel, ivec2 last) {
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 8; y++) {
        for (int x = 0; x < 8; x++) {
            ivec2 at = min(texel * 8 + ivec2(x, y), last);
            float material = texelFetch(colortex1, at, 0).b;
            bool lava = abs(material - MAT_LAVA) < 0.05;
    #ifdef ORE_GLOW
            if (material > MAT_ORE - 0.05) {
                // An ore's halo has the mineral's colour and goes by the level set, not by how bright the texel is:
                // deep red and blue have next to no luma. In fog and blindness it fades with the ore.
                vec3 ore = min(texelFetch(colortex0, at, 0).rgb, vec3(8.0));
                float most = max(ore.r, max(ore.g, ore.b));
                sum += ore / max(most, 1.0e-4) * ORE_HALO * smoothstep(0.0, 0.25, most);
                continue;
            }
    #endif
            if ((material < MAT_LIGHT - 0.05 || material > MAT_WARM + 0.05) && !lava) continue;
            vec3 seen = min(texelFetch(colortex0, at, 0).rgb, vec3(8.0));
            if (lava) {
                // The same for every texel: by its brightness the halo would come and go with the moving texture.
                sum += LAVA_HALO * min(EMISSIVE_STRENGTH, 1.0) * smoothstep(0.0, 0.25, seen.r);
                continue;
            }
            bool glowstone = abs(material - MAT_GLOWSTONE) < 0.015;
            if (glowstone || abs(material - MAT_SEA_LANTERN) < 0.015) {
                sum += (glowstone ? GLOWSTONE_HALO : SEA_LANTERN_HALO) * min(EMISSIVE_STRENGTH, 1.0) * max(luma(seen) / SHINE - 0.1, 0.0);
                continue;
            }
            float strength = max(luma(seen) - 0.45, 0.0);
            vec3 hue = seen / max(max(seen.r, max(seen.g, seen.b)), 1.0e-4);
            hue = material > MAT_WARM - 0.05 ? vec3(1.0, 0.48, 0.20) : hue * hue;
            sum += hue * strength;
        }
    }
    return sum / 64.0;
}
#endif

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

    ivec2 here = ivec2(gl_FragCoord.xy);
    ivec2 whole = ivec2(size);
#ifdef BLOOM_GATHER
    ivec2 eighth = here - glowTile(0, whole);
    if (all(greaterThanEqual(eighth, ivec2(0))) && all(lessThan(eighth, whole / 8))) result = gatherLights(eighth, whole - 1);
#else
    for (int i = 1; i <= 3; i++) {
        ivec2 spot = here - glowTile(i, whole);
        ivec2 span = glowSize(i, whole);
        if (any(lessThan(spot, ivec2(0))) || any(greaterThanEqual(spot, span))) continue;
        vec2 uv = (vec2(spot) + 0.5) / vec2(span);
    #ifdef BLOOM_BLUR_X
        // Sideways, and at once from the tile with the lights to this one.
        result = blurGlow(uv, vec2(GLOW_SIGMA(i) * viewHeight / viewWidth, 0.0), 0, whole, vec2(0.0, 0.25 / float(span.y)));
    #else
        result = blurGlow(uv, vec2(0.0, GLOW_SIGMA(i)), i, whole, vec2(0.0));
    #endif
    }
#endif

    gl_FragData[0] = vec4(result, 1.0);
}
