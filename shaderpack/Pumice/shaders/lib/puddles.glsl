/*
    Pumice - puddles

    In rain, water gathers on level ground under the open sky. Needs: frameTimeCounter.
*/

// How much a spot on the ground lies under water, for how wet it is.
float puddleAt(vec2 place, float wet) {
    float hollow = bumps(place * 0.23) * 0.62 + bumps(place * 0.61 + 17.3) * 0.28 + bumps(place * 1.9 + 5.1) * 0.10;
    float level = mix(0.95, 0.51, wet);
    return smoothstep(level, level + 0.07, hollow) * smoothstep(0.0, 0.2, wet);
}

// Nearly still, so the mirror image is clear; rain keeps it moving a little.
vec3 puddleNormal(vec2 place, float dist) {
    const float e = 0.1;
    vec2 p = place * 2.3 + vec2(frameTimeCounter * 0.7, frameTimeCounter * 0.5);
    float h = bumps(p);
    vec2 slope = vec2(bumps(p + vec2(e, 0.0)) - h, bumps(p + vec2(0.0, e)) - h) / e;
    return normalize(vec3(-slope.x * 0.008, 1.0, -slope.y * 0.008) * vec3(1.0 - smoothstep(12.0, 50.0, dist), 1.0, 1.0 - smoothstep(12.0, 50.0, dist)));
}
