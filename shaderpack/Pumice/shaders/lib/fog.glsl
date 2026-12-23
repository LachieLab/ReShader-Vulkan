/*
    Pumice - fog

    Needs lib/sky.glsl plus: far, fogStart, fogEnd, isEyeInWater, blindness, darknessFactor.
*/

// How much of a point at this position (relative to the camera, world axes) is hidden by fog.
float fogAmount(vec3 playerPos) {
    float dist = length(playerPos);

    if (isEyeInWater == 1) return 1.0 - exp(-dist * 0.045 * FOG_DENSITY);
    if (isEyeInWater == 2) return 1.0 - exp(-dist * 1.4);
    if (isEyeInWater == 3) return 1.0 - exp(-dist * 0.8);

    float amount = 0.0;
#ifdef FOG
    // The game's own fog range: thick in rain, storms and the Nether, thin on a clear day.
    float range = clamp((dist - fogStart) / max(fogEnd - fogStart, 1.0), 0.0, 1.0);
    amount = 1.0 - exp(-range * range * 2.2 * FOG_DENSITY);
#endif
    // The edge of the loaded world always fades out.
    float border = smoothstep(far * 0.82, far, length(playerPos.xz));
    return max(amount, border);
}

vec3 fogColorAt(vec3 playerPos) {
    if (isEyeInWater != 0) return pumiceFog * (isEyeInWater == 2 ? 2.0 : 1.0);
    vec3 dir = normalize(playerPos);
    // Distant terrain meets the sky behind it; keep the lookup near the horizon.
    return skyGradient(normalize(vec3(dir.x, max(dir.y, 0.0) * 0.35, dir.z)));
}

vec3 applyFog(vec3 color, vec3 playerPos) {
    // On a clear day most of what is in view lies before the fog.
    float amount = fogAmount(playerPos);
    if (amount > 0.0) color = mix(color, fogColorAt(playerPos), amount);
    float dark = max(blindness, darknessFactor);
    if (dark > 0.0) color *= mix(1.0, exp(-length(playerPos) * 0.35), dark);
    return color;
}
