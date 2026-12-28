/*
    Pumice - clouds: the game's own pattern, with rounded edges, lit by the sun, the sky and the moon.
*/
const float CLOUD_CELL = 12.0;
const float CLOUD_THICK = 6.0;

float cloudCell(ivec2 c) { return step(0.1, texelFetch(colortex7, c & 255, 0).a); }

float cloudCover(vec2 p) {
    p = (p + vec2(cloudTime, 3.96)) / CLOUD_CELL - 0.5;
    ivec2 c = ivec2(floor(p));
    vec2 f = smoothstep(0.22, 0.78, p - vec2(c));
    return mix(mix(cloudCell(c), cloudCell(c + ivec2(1, 0)), f.x), mix(cloudCell(c + ivec2(0, 1)), cloudCell(c + ivec2(1, 1)), f.x), f.y);
}

// Above nought inside a cloud.
float cloudInside(vec3 p) {
    float h = abs((p.y - cloudHeight) / CLOUD_THICK * 2.0 - 1.0);
    return cloudCover(p.xz) - (0.42 + 0.5 * h * h * h * h);
}

vec4 cloudsAt(vec3 dir, float scene) {
    float toLow = (cloudHeight - cameraPosition.y) / dir.y, toHigh = toLow + CLOUD_THICK / dir.y;
    float first = max(min(toLow, toHigh), 0.0), last = min(max(toLow, toHigh), 1100.0);
    if (last <= first || first > scene) return vec4(0.0);
    const int STEPS = 14;
    float stride = (last - first) / float(STEPS), t = first, before = first;
    bool hit = false;
    for (int i = 0; i <= STEPS; i++) {
        t = first + stride * float(i);
        if (cloudInside(cameraPosition + dir * t) > 0.0) { hit = true; break; }
        before = t;
    }
    if (!hit) return vec4(0.0);
    for (int j = 0; j < 5; j++) {
        float m = (before + t) * 0.5;
        if (cloudInside(cameraPosition + dir * m) > 0.0) t = m; else before = m;
    }
    if (t > scene) return vec4(0.0);
    vec3 at = cameraPosition + dir * t;
    float up = clamp((at.y - cloudHeight) / CLOUD_THICK, 0.0, 1.0);
    vec3 sunDir = mat3(gbufferModelViewInverse) * (sunPosition * 0.01);
    // Thinner towards the light: brighter.
    float open = clamp(0.5 - cloudInside(at + sunDir * 5.0) * 0.8, 0.0, 1.0);
    // The rim, where little cloud lies ahead, lets light through.
    float rim = 1.0 - smoothstep(0.0, 0.5, cloudInside(at + dir * 5.0));
    float day = smoothstep(-0.2, 0.1, pumiceSunHeight);
    vec3 color = pumiceSkyLight * (1.0 - 0.6 * pumiceDusk) * mix(0.12, 0.78 + 0.32 * up, day) + pumiceLight * (0.06 + 0.16 * up + 0.14 * open + 0.12 * rim);
    // After sunset the clouds still catch the light that has left the ground.
    color += vec3(1.0, 0.44, 0.24) * pumiceDusk * (0.18 + 0.20 * up + 0.16 * rim);
    float away = 1.0 - exp(-t * t / 360000.0);
    away = max(away, 1.0 - exp(-t * pumiceRainFog));
    return vec4(mix(color, skyGradient(dir), away), 0.92);
}
