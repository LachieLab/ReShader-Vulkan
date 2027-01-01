/*
    Pumice - fog

    Needs lib/sky.glsl plus: far, fogStart, fogEnd, pumiceRainFog, isEyeInWater, blindness, darknessFactor.
*/

// Where the terrain drawn ends in 64 directions round the player, in blocks: with a mod that draws distant terrain
// that is where its terrain ends, which is nearer on one side than on another; without one it is the render distance.
// Only ReShader knows these. Elsewhere they are nought, and `far` stands in.
uniform mat4 reshaderTerrainEnd0;
uniform mat4 reshaderTerrainEnd1;
uniform mat4 reshaderTerrainEnd2;
uniform mat4 reshaderTerrainEnd3;

// How much of the sky's light there is here or where the camera is: air underground does not have the colour of the sky.
float fogOpen = 1.0;

// How thick the air is in rain, for every block of the way.
uniform float pumiceRainFog;

float terrainEndAt(int direction) {
    direction &= 63;
    int column = (direction >> 2) & 3, row = direction & 3;
    if (direction < 16) return reshaderTerrainEnd0[column][row];
    if (direction < 32) return reshaderTerrainEnd1[column][row];
    if (direction < 48) return reshaderTerrainEnd2[column][row];
    return reshaderTerrainEnd3[column][row];
}

// How far off the terrain ends in the direction of a place, counted from the camera.
float terrainEnd(vec2 place) {
#ifdef GB_CLOUDS
    return far;
#else
    float turn = place.y / max(abs(place.x) + abs(place.y), 0.001);
    float direction = ((place.x >= 0.0 ? turn : 2.0 - turn) + 1.0) * 16.0;
    float below = floor(direction);
    float end = mix(terrainEndAt(int(below)), terrainEndAt(int(below) + 1), direction - below);
    return end > 0.0 ? end : far;
#endif
}

// The haze alone hides half of a place at most, however far off it is.
#define HAZE_MOST 0.7

// Haze of the open air on a dry day, for every block of the way at sea level, and how high the camera is above the sea.
uniform float pumiceHaze;
uniform float pumiceEyeY;

// How much air there is on the way to a place: the air thins with height, so a valley far off is paler than the
// mountain behind it, and from a peak the land below lies in haze.
float hazeThickness(vec3 playerPos, float dist) {
#if HAZE_LEVEL > 0 && !defined NETHER && !defined END && !defined GB_CLOUDS
    float from = clamp(pumiceEyeY * 0.02, -1.0, 10.0);
    float to = clamp((pumiceEyeY + playerPos.y) * 0.02, -1.0, 10.0);
    float rise = to - from;
    float air = abs(rise) < 0.02 ? exp(-from) : (exp(-from) - exp(-to)) / rise;
    return dist * air * pumiceHaze * (float(HAZE_LEVEL) * 0.01);
#else
    return 0.0;
#endif
}

// How much of a point at this position (relative to the camera, world axes) is hidden by fog.
float fogAmount(vec3 playerPos) {
    float dist = length(playerPos);

    if (isEyeInWater == 1) return 1.0 - exp(-dist * 0.03 * FOG_DENSITY);
    if (isEyeInWater == 2) return 1.0 - exp(-dist * 1.4);
    if (isEyeInWater == 3) return 1.0 - exp(-dist * 0.8);

    // How much of the way to the end of the terrain it is, sideways, however high the camera is.
    float way = length(playerPos.xz) / terrainEnd(playerPos.xz);
    float amount = 0.0;
#ifdef FOG
    // The game's own fog range: thick in rain, storms and the Nether, thin on a clear day.
    float range = clamp((dist - fogStart) / max(fogEnd - fogStart, 1.0), 0.0, 1.0);
    float thickness = range * range * 2.2;
    #ifndef GB_CLOUDS
        // Haze that gathers towards the end of the terrain, so that the end is not seen coming.
        thickness += way * way * way * 1.5;
        thickness += dist * pumiceRainFog;
        // It never hides the land altogether: that is left to the end of the terrain.
        thickness += HAZE_MOST * (1.0 - exp(-hazeThickness(playerPos, dist) / HAZE_MOST)) * fogOpen;
    #endif
    amount = 1.0 - exp(-thickness * FOG_DENSITY);
#endif
    // The edge of the loaded world always fades out.
    return max(amount, smoothstep(0.8, 0.98, way));
}

// What water looks like from inside: lighter towards the surface, darker towards the bottom.
vec3 underwaterColor(vec3 dir) {
    return max(pumiceFog, pumiceFog.b * vec3(0.12, 0.40, 0.0)) * vec3(0.7, 0.8, 1.0) * mix(0.12, 0.5, smoothstep(-0.7, 0.5, dir.y));
}

vec3 fogColorAt(vec3 playerPos) {
    vec3 dir = normalize(playerPos);
    if (isEyeInWater == 1) return underwaterColor(dir);
    if (isEyeInWater != 0) return pumiceFog * (isEyeInWater == 2 ? 2.0 : 1.0);
#ifdef END
    // The glow stands far behind the islands; before them there is only a little of it.
    return endHaze(dir) + endVeil(dir) * 0.3;
#else
    // Haze in front of a mountain has the colour of the horizon. What is at the very end has the sky right behind it
    // and has to be lost in it.
    float atEnd = smoothstep(0.6, 0.95, length(playerPos.xz) / terrainEnd(playerPos.xz));
    // So has what is lost in the fog of rain long before the end.
    atEnd = max(atEnd, smoothstep(0.6, 0.95, 1.0 - exp(-length(playerPos) * pumiceRainFog)));
    dir.y *= dir.y > 0.0 ? mix(0.35, 1.0, atEnd) : atEnd;
    vec3 color = skyGradient(normalize(dir));
    #if HAZE_LEVEL > 0 && !defined NETHER
        // Haze between here and the end is lit by the sun, most of all towards it.
        if (hasSkylight == 1) {
            float toSun = dot(normalize(playerPos), mat3(gbufferModelViewInverse) * (sunPosition * 0.01)) * 0.5 + 0.5;
            color += pumiceSunGlow * ((0.26 + 0.14 * pumiceLow + (0.36 + 0.3 * pumiceLow) * toSun * toSun * toSun) * (1.0 - atEnd) * min(float(HAZE_LEVEL) * 0.01, 1.5));
        }
    #endif
    return color;
#endif
}

vec3 applyFog(vec3 color, vec3 playerPos) {
    // On a clear day most of what is in view lies before the fog.
    float amount = fogAmount(playerPos);
    if (amount > 0.0) color = mix(color, fogColorAt(playerPos) * (isEyeInWater == 0 ? fogOpen : 1.0), amount);
    float dark = max(blindness, darknessFactor);
    if (dark > 0.0) color *= mix(1.0, exp(-length(playerPos) * 0.35), dark);
    return color;
}
