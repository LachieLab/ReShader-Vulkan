/*
    Pumice - sky and light colours

    The sky is built from the game's own sky and fog colours, so biomes, weather, dimensions
    and whatever other mods do to them carry through. Needs: sunPosition, upPosition,
    skyColor, fogColor, rainStrength, hasSkylight, gbufferModelViewInverse.

    The programs in world-1 and world1 define NETHER and END.
*/

#ifdef END
uniform float endFlashIntensity;
#endif

// Height of the sun above the horizon, -1 to 1.
float sunHeight() {
    return dot(normalize(sunPosition), normalize(upPosition));
}

// 0 at night, 1 by day.
float dayAmount(float height) {
    return smoothstep(-0.24, 0.2, height);
}

// 1 while the sun is close to the horizon.
float duskAmount(float height) {
    return (1.0 - smoothstep(0.0, 0.32, abs(height))) * (1.0 - rainStrength);
}

// Colour of the light the shadow map belongs to: the sun by day, the moon by night.
vec3 lightColor(float height) {
#if defined NETHER
    return vec3(0.0);
#elif defined END
    return vec3(0.58, 0.46, 0.92) * 0.8;
#else
    if (hasSkylight == 0) return vec3(0.0);
    vec3 sun = mix(vec3(1.0, 0.42, 0.16), vec3(1.0, 0.93, 0.80), smoothstep(0.02, 0.38, height)) * 3.1;
    vec3 moon = vec3(0.30, 0.42, 0.75) * 0.36;
    // Both fade out at the horizon, where the game swaps one for the other.
    float edge = smoothstep(0.0, 0.09, abs(height));
    vec3 light = (height > 0.0 ? sun : moon) * edge;
    return light * (1.0 - 0.85 * rainStrength);
#endif
}

// How much of the sky's light reaches a spot with this sky light level.
float skyAccess(float level) {
#if defined NETHER
    return 1.0;
#else
    return hasSkylight == 1 ? level * level : 1.0;
#endif
}

// Light arriving from the whole sky.
vec3 skyLightColor(float height) {
#if defined NETHER
    // No sky, but the place glows by itself.
    return toLinear(fogColor) * 1.6 + vec3(0.13, 0.10, 0.09);
#elif defined END
    return vec3(0.17, 0.13, 0.27) + vec3(0.42, 0.30, 0.62) * endFlashIntensity;
#else
    if (hasSkylight == 0) return toLinear(fogColor) * 0.9 + vec3(0.11, 0.10, 0.12);
    float day = dayAmount(height);
    vec3 dayColor = mix(vec3(0.40, 0.52, 0.78), vec3(0.50, 0.52, 0.56), rainStrength) * (0.95 - 0.15 * rainStrength);
    vec3 nightColor = vec3(0.100, 0.135, 0.220);
    vec3 color = mix(nightColor, dayColor, day);
    color += vec3(0.25, 0.10, 0.02) * duskAmount(height) * day;
    return color;
#endif
}

// Colour of the sky in a world space direction.
vec3 skyGradient(vec3 dir, float height) {
#if defined NETHER
    return toLinear(fogColor);
#elif defined END
    // A dim violet haze; the game's own End sky is laid over it.
    return vec3(0.030, 0.018, 0.055) * (1.0 + 0.7 * (1.0 - abs(dir.y))) * (1.0 + 3.0 * endFlashIntensity);
#else
    vec3 horizon = toLinear(fogColor);
    if (hasSkylight == 0) return horizon;

    vec3 zenith = toLinear(skyColor);
    float day = dayAmount(height);
    // The game's colours are made for a display; give the daytime sky the range of the scene.
    float gain = mix(1.0, 1.55, day);
    zenith *= gain * mix(1.0, 0.8, day);
    horizon *= gain;

    vec3 sunDir = mat3(gbufferModelViewInverse) * normalize(sunPosition);
    float toSun = max(dot(normalize(dir.xz + 1.0e-5), normalize(sunDir.xz + 1.0e-5)), 0.0);
    float dusk = duskAmount(height);
    horizon = mix(horizon, vec3(1.25, 0.50, 0.14), dusk * (0.25 + 0.6 * toSun * toSun));
    zenith = mix(zenith, zenith * vec3(0.85, 0.75, 1.05), dusk);

    float up = dir.y;
    vec3 color = mix(horizon, zenith, 1.0 - exp(-max(up, 0.0) * 3.2));
    // Below the horizon the sky settles into a slightly darker haze.
    color *= 1.0 - 0.3 * smoothstep(0.0, -0.5, up);

    // Glow around the sun.
    float sunDot = max(dot(dir, sunDir), 0.0);
    vec3 glowColor = mix(vec3(1.0, 0.45, 0.15), vec3(1.0, 0.85, 0.65), smoothstep(0.0, 0.4, height));
    float glow = pow(sunDot, 12.0) * 0.22 + pow(sunDot, 180.0) * 0.6;
    color += glowColor * glow * smoothstep(-0.12, 0.05, height) * (1.0 - rainStrength);
    return color;
#endif
}
