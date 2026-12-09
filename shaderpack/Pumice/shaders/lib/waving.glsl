/*
    Pumice - plants and leaves moving in the wind

    Needs: frameTimeCounter, rainStrength.
*/

vec3 waveOffset(vec3 worldPos, float id, bool top) {
    float time = frameTimeCounter * WAVING_SPEED;
    float strength = 1.0 + rainStrength;
    vec3 offset = vec3(0.0);

#ifdef WAVING_PLANTS
    if ((id == float(ID_PLANT) && top) || id == float(ID_TALL_PLANT)) {
        // The upper half of a tall plant moves as a whole, joined to the lower half's tips.
        float amount = id == float(ID_TALL_PLANT) && top ? 1.5 : 1.0;
        float phase = worldPos.x * 0.7 + worldPos.z * 0.5;
        offset.x = sin(time * 1.7 + phase) * 0.07 + sin(time * 0.6 + phase * 0.31) * 0.05;
        offset.z = cos(time * 1.3 + phase * 1.3) * 0.06;
        offset *= amount * strength;
    }
    if (id == float(ID_HANGING) && !top) {
        float phase = worldPos.x * 0.6 + worldPos.z * 0.8 + worldPos.y * 0.4;
        offset.x = sin(time * 1.2 + phase) * 0.035 * strength;
        offset.z = cos(time * 0.9 + phase) * 0.035 * strength;
    }
#endif
#ifdef WAVING_LEAVES
    if (id == float(ID_LEAVES)) {
        float phase = dot(worldPos, vec3(0.9, 0.6, 0.8));
        offset.x = sin(time * 1.1 + phase) * 0.025;
        offset.y = sin(time * 1.6 + phase * 1.7) * 0.018;
        offset.z = cos(time * 0.9 + phase * 1.2) * 0.025;
        offset *= strength;
    }
#endif
    return offset;
}
