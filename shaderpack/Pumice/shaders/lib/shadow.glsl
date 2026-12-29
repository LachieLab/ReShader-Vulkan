/*
    Pumice - shadow map lookups

    The shadow map is stretched towards the player, where its detail is needed.
*/

const float SHADOW_STRETCH = 0.9;
const float SHADOW_DEPTH = 0.25;

float shadowStretch(vec2 xy) {
    return length(xy) * SHADOW_STRETCH + (1.0 - SHADOW_STRETCH);
}

// From the shadow view's clip space to where the shadow map stores it.
vec3 distortShadow(vec3 clip) {
    return vec3(clip.xy / shadowStretch(clip.xy), clip.z * SHADOW_DEPTH);
}

#ifdef SHADOW_LOOKUP
// Light reaching a point, 0 to 1 per channel. playerPos is relative to the camera in world axes. Past the shadow map, beyond is how much
// of the light the thing itself lets through to the point.
vec3 shadowLight(vec3 playerPos, vec3 worldNormal, float ndl, float skyLight, float beyond) {
    // Without sky light there is no sun to speak of; this also stops leaks deep underground.
#if !defined SHADOWS || defined NETHER
    return vec3(smoothstep(0.55, 0.95, skyLight));
#else
    float open = smoothstep(0.0, 0.12, skyLight);
    if (open <= 0.0) return vec3(0.0);
    vec3 clip = (shadowProjection * (shadowModelView * vec4(playerPos, 1.0))).xyz;
    // Most of the distant land lies outside the shadow map altogether.
    if (max(abs(clip.x), abs(clip.y)) > 1.0) return vec3(beyond * smoothstep(0.55, 0.95, skyLight));
    float stretch = shadowStretch(clip.xy);

    // Step off the surface by about a texel, more so where the light grazes it.
    float texel = 2.0 * shadowDistance / float(shadowMapResolution) * stretch;
    vec3 offset = worldNormal * texel * (1.2 + 2.4 * (1.0 - ndl));
    clip += mat3(shadowProjection) * (mat3(shadowModelView) * offset);

    float edge = max(abs(clip.x), abs(clip.y));
    // Slowly, over the outer half, so that no edge of shadows moves along with the player.
    float inside = 1.0 - smoothstep(0.45, 0.97, edge);
    if (inside <= 0.0 || abs(clip.z) >= 1.0) return vec3(beyond * smoothstep(0.55, 0.95, skyLight));

    vec3 pos = distortShadow(clip) * 0.5 + 0.5;
    float bias = 0.00012;

#if SHADOW_FILTER == 0
    float lit = step(pos.z - bias, texture2D(shadowtex1, pos.xy).r);
#else
    // An even square of 3 or 5 texels, those at its rim counted by how much of them it covers. The same spot in the
    // world gives the same answer wherever it is on screen, so edges do not shimmer. Four texels are read at a time.
    const int PAIRS = SHADOW_FILTER + 1;
    const float SIDE = float(2 * PAIRS - 1);
    vec2 at = pos.xy * float(shadowMapResolution) - 0.5 * SIDE;
    vec2 first = floor(at);
    vec2 part = at - first;
    float lit = 0.0;
    for (int y = 0; y < PAIRS; y++) {
        for (int x = 0; x < PAIRS; x++) {
            // Texels are gathered in the order (0, 1), (1, 1), (1, 0), (0, 0).
            vec4 open4 = step(vec4(pos.z - bias), textureGather(shadowtex1, (first + vec2(2 * x, 2 * y) + 1.0) / float(shadowMapResolution)));
            vec2 low = vec2(x == 0 ? 1.0 - part.x : 1.0, y == 0 ? 1.0 - part.y : 1.0);
            vec2 high = vec2(x == PAIRS - 1 ? part.x : 1.0, y == PAIRS - 1 ? part.y : 1.0);
            lit += dot(open4, vec4(low.x * high.y, high.x * high.y, high.x * low.y, low.x * low.y));
        }
    }
    lit /= SIDE * SIDE;
#endif

    vec3 light = vec3(lit);
#ifdef COLORED_SHADOWS
    if (lit > 0.0 && texture2D(shadowtex0, pos.xy).r < pos.z - bias) {
        // Something see-through is in the way: it tints the light.
        light *= texture2D(shadowcolor0, pos.xy).rgb;
    }
#endif
    return mix(vec3(beyond * smoothstep(0.55, 0.95, skyLight)), light, inside) * open;
#endif
}
#endif
