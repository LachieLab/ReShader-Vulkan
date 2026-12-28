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
uniform float pumiceLow;       // 1 while the sun is low
uniform float pumiceSet;       // 1 from just before sunset on
uniform vec3 pumiceBand;       // of the horizon below a low sun
uniform vec3 pumiceAway;       // and opposite it

// Colour of the light the shadow map belongs to: the sun by day, the moon by night.
vec3 lightColor() {
#if defined NETHER
    return vec3(0.0);
#elif defined END
    return vec3(0.46, 0.28, 0.84) * 0.64;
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
    return vec3(0.145, 0.10, 0.25) + vec3(0.42, 0.30, 0.62) * endFlashIntensity;
#else
    return pumiceSkyLight;
#endif
}

#ifdef END
// A dim violet haze; the game's own End sky is laid over it.
vec3 endHaze(vec3 dir) {
    return vec3(0.030, 0.018, 0.055) * (1.0 + 0.7 * (1.0 - abs(dir.y))) * (1.0 + 3.0 * endFlashIntensity);
}

// Light over the horizon all round, with faint rays standing in it.
vec3 endVeil(vec3 dir) {
    float turn = atan(dir.z, dir.x + 1.0e-5);
    float rays = 0.8 + 0.2 * sin(turn * 3.0 + 1.5 * sin(turn * 2.0)) + 0.16 * sin(turn * 31.0 + 3.0 * sin(turn * 9.0)) * smoothstep(0.03, 0.25, abs(dir.y));
    return vec3(0.33, 0.125, 0.56) * rays * exp(-abs(dir.y) * 4.5) * (1.0 + 1.5 * endFlashIntensity);
}
#endif

// Colour of the sky in a world space direction.
vec3 skyGradient(vec3 dir) {
#if defined NETHER
    // The air glows in the biome's colour, most of all low down over the lava.
    vec3 hue = pumiceFog / max(pumiceFog.r, max(pumiceFog.g, max(pumiceFog.b, 0.0001)));
    // Pale colours get deeper, strong ones a little paler.
    float strong = 1.0 - min(hue.r, min(hue.g, hue.b));
    return max(pumiceFog, pow(hue, vec3(mix(2.4, 0.8, strong))) * 0.16) * mix(1.4, 0.25, smoothstep(-0.05, 0.4, dir.y));
#elif defined END
    return endHaze(dir) + endVeil(dir);
#else
    if (hasSkylight == 0) return pumiceFog;

    vec3 sunDir = mat3(gbufferModelViewInverse) * (sunPosition * 0.01);
    vec3 horizon = pumiceHorizon;
    vec3 zenith = pumiceZenith;
    if (pumiceLow > 0.0) {
        float toSun = dot(normalize(dir.xz + 1.0e-5), normalize(sunDir.xz + 1.0e-5)) * 0.5 + 0.5;
        horizon = mix(horizon, mix(pumiceAway, pumiceBand, toSun * toSun * toSun), pumiceLow);
        zenith = mix(zenith, vec3(luma(zenith)) * vec3(0.62, 0.68, 0.85), pumiceSet * 0.65);
    }

    float up = dir.y;
    vec3 color = mix(horizon, zenith, 1.0 - exp(-max(up, 0.0) * mix(3.2, 6.5, pumiceSet)));
    // Once the sun is down the land lies in the shade, and only a band above it still glows.
    color = mix(color, pumiceAway * 0.75, 0.85 * pumiceLow * (1.0 - smoothstep(-0.15, 0.08, pumiceSunHeight)) * (1.0 - smoothstep(-0.2, 0.03, up)));
    // Below the horizon the sky settles into a slightly darker haze.
    color *= 1.0 - 0.3 * smoothstep(0.0, -0.5, up);

    // Glow around the sun.
    float sunDot = max(dot(dir, sunDir), 0.0);
    return color + pumiceSunGlow * (pow(sunDot, 12.0) * 0.22 + pow(sunDot, 180.0) * 0.6);
#endif
}
