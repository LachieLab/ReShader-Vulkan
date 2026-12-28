/*
    Pumice - the glow around lights

    Tiles in colortex2, around the bloom's: 0 an eighth of the image, the light blocks alone;
    3 an eighth, 1 a sixteenth and 2 a thirty-second: the same spread out a little, more and widely. Together they are
    bright at the light and reach far, as one bell curve cannot. Needs: colortex2.
*/

#define GLOW_SIGMA(i) (i == 3 ? 0.013 : i == 1 ? 0.034 : 0.085)

ivec2 glowTile(int i, ivec2 whole) {
    int x = whole.x / 4 + 4;
    if (i == 0) return ivec2(x, 0);
    if (i == 3) return ivec2(0, whole.y / 4 + 4);
    return ivec2(i == 1 ? x : x + whole.x / 16 + 4, whole.y / 8 + 4);
}

ivec2 glowSize(int i, ivec2 whole) {
    return whole / (i == 0 || i == 3 ? 8 : i == 1 ? 16 : 32);
}

vec3 glowAt(vec2 uv, int i, ivec2 whole) {
    vec2 span = vec2(glowSize(i, whole));
    return texture2D(colortex2, (vec2(glowTile(i, whole)) + clamp(uv * span, vec2(0.5), span - 0.5)) / vec2(whole)).rgb;
}

// A bell curve of standard deviation sigma (in parts of the image), cut off at three of them.
vec3 blurGlow(vec2 uv, vec2 sigma, int from, ivec2 whole, vec2 aside) {
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int k = -18; k <= 18; k++) {
        float t = float(k) / 6.0;
        float weight = exp(-0.5 * t * t);
        vec2 at = uv + sigma * t;
        // Nothing comes from beyond the edge of the image.
        if (at.x > 0.0 && at.x < 1.0 && at.y > 0.0 && at.y < 1.0) sum += weight * 0.5 * (glowAt(at + aside, from, whole) + glowAt(at - aside, from, whole));
        weights += weight;
    }
    return sum / weights;
}
