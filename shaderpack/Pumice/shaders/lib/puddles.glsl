/*
    Pumice - puddles

    In rain, water gathers on level ground under the open sky. Needs: frameTimeCounter, rainStrength.
*/

// How much a spot on the ground lies under water (x), and how damp the ground there is (y), for how wet it is. A puddle is a
// few blocks wide, has a crisp edge, and lies in a wider damp spot. Water gathers only here and there, in stretches some
// tens of blocks apart; most of the ground is merely wet.
vec2 puddleAt(vec2 place, float wet) {
    float hollow = bumps(place * 0.37) * 0.60 + bumps(place * 0.93 + 17.3) * 0.29 + bumps(place * 2.7 + 5.1) * 0.11;
    float low = bumps(place * 0.043 + 3.7) * 0.65 + bumps(place * 0.11 + 11.0) * 0.35;
    hollow -= (1.0 - smoothstep(0.52, 0.70, low)) * 0.30;
    float level = mix(0.95, 0.59, wet);
    return vec2(smoothstep(level, level + 0.02, hollow), smoothstep(level - 0.07, level + 0.02, hollow)) * smoothstep(0.0, 0.2, wet);
}

// The slope of the rings drops make: one drop at a time in every cell, each time in another spot.
vec2 dropRings(vec2 p, float time) {
    vec2 cell = floor(p);
    float own = fract(sin(dot(mod(cell, 512.0), vec2(12.9898, 78.233))) * 4375.85);
    float turn = time + own;
    float age = fract(turn);
    vec2 spot = 0.3 + 0.4 * fract(vec2(own * 17.0, own * 43.0) + floor(turn) * vec2(0.618, 0.414));
    vec2 from = p - cell - spot;
    float away = length(from);
    float wave = (away - age * 0.3) * 40.0;
    return from / max(away, 0.001) * sin(wave) * exp(-wave * wave * 0.06) * (1.0 - age);
}

// Nearly still, so the mirror image is clear; rain keeps it moving a little.
vec3 puddleNormal(vec2 place, float dist) {
    const float e = 0.1;
    vec2 p = place * 2.3 + vec2(frameTimeCounter * 0.7, frameTimeCounter * 0.5);
    float h = bumps(p);
    vec2 slope = vec2(bumps(p + vec2(e, 0.0)) - h, bumps(p + vec2(0.0, e)) - h) / e;
    slope *= 0.008;
    if (rainStrength > 0.0 && dist < 24.0) {
        vec2 rings = dropRings(place * 1.4, frameTimeCounter * 1.3) + dropRings(place * 1.9 + 7.7, frameTimeCounter * 1.6);
        slope += rings * 0.12 * rainStrength * (1.0 - smoothstep(10.0, 24.0, dist));
    }
    return normalize(vec3(-slope.x, 1.0, -slope.y) * vec3(1.0 - smoothstep(12.0, 50.0, dist), 1.0, 1.0 - smoothstep(12.0, 50.0, dist)));
}
