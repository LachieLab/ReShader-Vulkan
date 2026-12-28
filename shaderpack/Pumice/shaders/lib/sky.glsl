/*
    Pumice - sky and light colours

    The sky is built from the game's own sky and fog colours, so biomes, weather, dimensions
    and whatever other mods do to them carry through. Needs: sunPosition, hasSkylight,
    gbufferModelViewInverse.

    What is the same for the whole frame is worked out in shaders.properties, once.

    The programs in world-1 and world1 define NETHER and END.
*/

#ifdef END
uniform float endFlashIntensity;
#endif

uniform float pumiceSunHeight; // -1 to 1
uniform float pumiceDusk;      // 1 while the sun is close to the horizon
uniform vec3 pumiceLight;      // of the sun or moon
uniform vec3 pumiceSkyLight;   // from the whole sky
uniform vec3 pumiceFog;        // fogColor in linear light
uniform vec3 pumiceHorizon;
uniform vec3 pumiceZenith;
uniform vec3 pumiceSunGlow;

// Colour of the light the shadow map belongs to: the sun by day, the moon by night.
vec3 lightColor() {
#if defined NETHER
    return vec3(0.0);
#elif defined END
    return vec3(0.58, 0.46, 0.92) * 0.8;
#else
    return pumiceLight;
#endif
}

// How much of the sky's light reaches a spot with this sky light level.
float skyAccess(float level) {
#if defined NETHER
    return 1.0;
#else
    // Under trees and eaves about the square of the level; further inside, where the sky is out of sight, still less.
    return hasSkylight == 1 ? level * level * mix(0.35, 1.0, smoothstep(0.3, 0.9, level)) : 1.0;
#endif
}

// Light arriving from the whole sky.
vec3 skyLightColor() {
#if defined NETHER
    // No sky, but the place glows by itself.
    return pumiceFog * 1.6 + vec3(0.13, 0.10, 0.09);
#elif defined END
    return vec3(0.17, 0.13, 0.27) + vec3(0.42, 0.30, 0.62) * endFlashIntensity;
#else
    return pumiceSkyLight;
#endif
}

// Colour of the sky in a world space direction.
vec3 skyGradient(vec3 dir) {
#if defined NETHER
    return pumiceFog;
#elif defined END
    // A dim violet haze; the game's own End sky is laid over it.
    return vec3(0.030, 0.018, 0.055) * (1.0 + 0.7 * (1.0 - abs(dir.y))) * (1.0 + 3.0 * endFlashIntensity);
#else
    if (hasSkylight == 0) return pumiceFog;

    vec3 sunDir = mat3(gbufferModelViewInverse) * (sunPosition * 0.01);
    vec3 horizon = pumiceHorizon;
    if (pumiceDusk > 0.0) {
        float toSun = max(dot(normalize(dir.xz + 1.0e-5), normalize(sunDir.xz + 1.0e-5)), 0.0);
        horizon = mix(horizon, vec3(1.25, 0.50, 0.14), pumiceDusk * (0.25 + 0.6 * toSun * toSun));
    }

    float up = dir.y;
    vec3 color = mix(horizon, pumiceZenith, 1.0 - exp(-max(up, 0.0) * 3.2));
    // Below the horizon the sky settles into a slightly darker haze.
    color *= 1.0 - 0.3 * smoothstep(0.0, -0.5, up);

    // Glow around the sun.
    float sunDot = max(dot(dir, sunDir), 0.0);
    return color + pumiceSunGlow * (pow(sunDot, 12.0) * 0.22 + pow(sunDot, 180.0) * 0.6);
#endif
}
