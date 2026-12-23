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
// Light reaching a point, 0 to 1 per channel. playerPos is relative to the camera in world axes.
vec3 shadowLight(vec3 playerPos, vec3 worldNormal, float ndl, float skyLight, vec2 fragCoord) {
    // Without sky light there is no sun to speak of; this also stops leaks deep underground.
#if !defined SHADOWS || defined NETHER
    return vec3(smoothstep(0.55, 0.95, skyLight));
#else
    float open = smoothstep(0.0, 0.12, skyLight);
    if (open <= 0.0) return vec3(0.0);
    vec3 clip = (shadowProjection * (shadowModelView * vec4(playerPos, 1.0))).xyz;
    float stretch = shadowStretch(clip.xy);

    // Step off the surface by about a texel, more so where the light grazes it.
    float texel = 2.0 * shadowDistance / float(shadowMapResolution) * stretch;
    vec3 offset = worldNormal * texel * (1.2 + 2.4 * (1.0 - ndl));
    clip += mat3(shadowProjection) * (mat3(shadowModelView) * offset);

    float edge = max(abs(clip.x), abs(clip.y));
    float inside = 1.0 - smoothstep(0.86, 0.98, edge);
    if (inside <= 0.0 || abs(clip.z) >= 1.0) return vec3(smoothstep(0.55, 0.95, skyLight));

    vec3 pos = distortShadow(clip) * 0.5 + 0.5;
    float bias = 0.00012;

#if SHADOW_FILTER == 0
    float lit = step(pos.z - bias, texture2D(shadowtex1, pos.xy).r);
#else
    #if SHADOW_FILTER == 1
        const int TAPS = 4;
        float radius = 1.1 / float(shadowMapResolution);
    #else
        const int TAPS = 8;
        float radius = 2.0 / float(shadowMapResolution);
    #endif
    float angle = pixelNoise(fragCoord) * 2.0 * PI;
    // A spiral of taps, turned differently for every pixel: from one to the next by the golden angle.
    vec2 turn = vec2(cos(angle), sin(angle));
    const mat2 GOLDEN = mat2(-0.7373667, 0.6754927, -0.6754927, -0.7373667);
    float lit = 0.0;
    for (int i = 0; i < TAPS; i++) {
        float r = radius * sqrt((float(i) + 0.5) / float(TAPS));
        lit += step(pos.z - bias, texture2D(shadowtex1, pos.xy + turn * r).r);
        turn = GOLDEN * turn;
    }
    lit /= float(TAPS);
#endif

    vec3 light = vec3(lit);
#ifdef COLORED_SHADOWS
    if (lit > 0.0 && texture2D(shadowtex0, pos.xy).r < pos.z - bias) {
        // Something see-through is in the way: it tints the light.
        light *= texture2D(shadowcolor0, pos.xy).rgb;
    }
#endif
    return mix(vec3(smoothstep(0.55, 0.95, skyLight)), light, inside) * open;
#endif
}
#endif
