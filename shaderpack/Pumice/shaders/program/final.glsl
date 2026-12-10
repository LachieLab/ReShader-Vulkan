/*
    Pumice - final

    Smooths jagged edges on the way to the screen and keeps the grain of textures crisp.

    The smoothing follows each edge to its two ends and blends a pixel by where it sits between
    them, so only the stair steps of an edge are softened; a pixel that merely differs from its
    surroundings, as the texels of a distant texture do, is left mostly alone.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform float viewWidth;
uniform float viewHeight;

float lumaAt(vec2 uv) {
    return luma(texture2D(colortex0, uv).rgb);
}

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;

#if ANTI_ALIASING > 0 || SHARPENING > 0
    vec2 pixel = 1.0 / vec2(viewWidth, viewHeight);
    vec3 north = texture2D(colortex0, texCoord + vec2(0.0, pixel.y)).rgb;
    vec3 south = texture2D(colortex0, texCoord - vec2(0.0, pixel.y)).rgb;
    vec3 east = texture2D(colortex0, texCoord + vec2(pixel.x, 0.0)).rgb;
    vec3 west = texture2D(colortex0, texCoord - vec2(pixel.x, 0.0)).rgb;
    vec3 centre = color;
    float smoothed = 0.0;
#endif

#if ANTI_ALIASING > 0
    float lumaM = luma(color);
    float lumaN = luma(north);
    float lumaS = luma(south);
    float lumaE = luma(east);
    float lumaW = luma(west);
    float lumaMin = min(lumaM, min(min(lumaN, lumaS), min(lumaE, lumaW)));
    float lumaMax = max(lumaM, max(max(lumaN, lumaS), max(lumaE, lumaW)));
    float range = lumaMax - lumaMin;

    if (range > max(AA_EDGE_MIN, lumaMax * AA_EDGE_RELATIVE)) {
        float lumaNE = lumaAt(texCoord + pixel);
        float lumaSW = lumaAt(texCoord - pixel);
        float lumaNW = lumaAt(texCoord + vec2(-pixel.x, pixel.y));
        float lumaSE = lumaAt(texCoord + vec2(pixel.x, -pixel.y));

        // Which way the edge runs: brightness bends most across it.
        float acrossRows = abs(lumaNW + lumaSW - 2.0 * lumaW) + 2.0 * abs(lumaN + lumaS - 2.0 * lumaM) + abs(lumaNE + lumaSE - 2.0 * lumaE);
        float acrossColumns = abs(lumaNW + lumaNE - 2.0 * lumaN) + 2.0 * abs(lumaW + lumaE - 2.0 * lumaM) + abs(lumaSW + lumaSE - 2.0 * lumaS);
        bool level = acrossRows >= acrossColumns;

        // The edge lies between this pixel and the neighbour that differs most from it.
        float lumaBefore = level ? lumaS : lumaW;
        float lumaAfter = level ? lumaN : lumaE;
        bool before = abs(lumaBefore - lumaM) >= abs(lumaAfter - lumaM);
        float lumaAcross = before ? lumaBefore : lumaAfter;
        float steepness = abs(lumaAcross - lumaM);
        float lumaEdge = 0.5 * (lumaAcross + lumaM);
        float across = (level ? pixel.y : pixel.x) * (before ? -1.0 : 1.0);

        // Walk along the edge both ways until it stops being one.
        vec2 start = texCoord + (level ? vec2(0.0, across * 0.5) : vec2(across * 0.5, 0.0));
        vec2 along = level ? vec2(pixel.x, 0.0) : vec2(0.0, pixel.y);
        float limit = steepness * 0.25;
        float backDistance = 0.0;
        float backLuma = 0.0;
        float frontDistance = 0.0;
        float frontLuma = 0.0;
        bool backDone = false;
        bool frontDone = false;
        for (int i = 0; i < AA_STEPS; i++) {
            float stride = i < 2 ? 1.0 : (i < 4 ? 2.0 : (i < 10 ? 4.0 : 8.0));
            if (!backDone) {
                backDistance += stride;
                backLuma = lumaAt(start - along * backDistance) - lumaEdge;
                backDone = abs(backLuma) >= limit;
            }
            if (!frontDone) {
                frontDistance += stride;
                frontLuma = lumaAt(start + along * frontDistance) - lumaEdge;
                frontDone = abs(frontLuma) >= limit;
            }
            if (backDone && frontDone) break;
        }

        // The nearer the closer end, the more this pixel takes from across the edge - as long as
        // the edge really ends there by turning towards this pixel's side.
        float nearest = min(backDistance, frontDistance);
        float endLuma = backDistance < frontDistance ? backLuma : frontLuma;
        float blend = ((lumaM - lumaEdge < 0.0) != (endLuma < 0.0)) ? 0.5 - nearest / (backDistance + frontDistance) : 0.0;

        // A pixel that stands out from all of its surroundings is evened out a little as well.
        float around = (2.0 * (lumaN + lumaS + lumaE + lumaW) + lumaNE + lumaNW + lumaSE + lumaSW) / 12.0;
        float lone = clamp(abs(around - lumaM) / range, 0.0, 1.0);
        lone = lone * lone * (3.0 - 2.0 * lone);
        blend = max(blend, lone * lone * 0.25 * float(AA_TEXTURE_SMOOTHING));

        color = texture2D(colortex0, texCoord + (level ? vec2(0.0, across * blend) : vec2(across * blend, 0.0))).rgb;
        smoothed = clamp(blend * 4.0, 0.0, 1.0);
    }
#endif

#if SHARPENING > 0
    // What was not smoothed is pushed away from the average of its surroundings, but never past
    // the darkest or brightest of them: detail gets crisper without halos. Where neighbours
    // differ wildly, as in far foliage, there is nothing to gain but flicker, so that is left.
    vec3 darkest = min(centre, min(min(north, south), min(east, west)));
    vec3 brightest = max(centre, max(max(north, south), max(east, west)));
    vec3 average = 0.25 * (north + south + east + west);
    float busy = smoothstep(0.15, 0.45, luma(brightest - darkest));
    float strength = 0.25 * float(SHARPENING) * (1.0 - busy) * (1.0 - smoothed);
    color = clamp(color + (centre - average) * strength, min(color, darkest), max(color, brightest));
#endif

    gl_FragColor = vec4(color, 1.0);
}
