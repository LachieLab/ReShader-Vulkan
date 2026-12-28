/*
    Pumice - composite

    Optional effects that need the finished scene: reflections of the world in water and
    shafts of light.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D depthtex0;
uniform sampler2D depthtex1;
uniform sampler2D shadowtex1;

uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform mat4 shadowModelView;
uniform mat4 shadowProjection;
uniform vec3 sunPosition;
uniform vec3 shadowLightPosition;
uniform ivec2 eyeBrightnessSmooth;
uniform float rainStrength;
uniform int isEyeInWater;
uniform int hasSkylight;
uniform float far;
uniform float fogStart;
uniform float fogEnd;
uniform float blindness;
uniform float darknessFactor;

#include "/lib/sky.glsl"
#include "/lib/fog.glsl"
#include "/lib/shadow.glsl"

vec3 viewPosition(vec2 uv, float depth) {
    vec4 p = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

#ifdef WATER_SSR
// Follows a ray through the scene; returns how surely it hit something, and where on screen.
float traceReflection(vec3 origin, vec3 direction, out vec2 hit) {
    float stride = 0.3 + 0.01 * length(origin);
    vec3 position = origin + direction * stride * 0.5;
    vec3 last = origin;
    bool inFront = true;
    hit = vec2(0.0);

    for (int i = 0; i < 32; i++) {
        vec4 clip = gbufferProjection * vec4(position, 1.0);
        if (clip.w <= 0.0) return 0.0;
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return 0.0;

        float behind = viewPosition(uv, texture2D(depthtex1, uv).r).z - position.z;
        if (behind > 0.0 && (inFront || behind < stride * 1.6 + 0.4)) {
            // Between this step and the last one, close in on where the ray went in.
            vec3 before = last;
            vec3 after = position;
            float gap = behind;
            hit = uv;
            for (int j = 0; j < 6; j++) {
                vec3 middle = (before + after) * 0.5;
                clip = gbufferProjection * vec4(middle, 1.0);
                uv = clip.xy / clip.w * 0.5 + 0.5;
                float depth = viewPosition(uv, texture2D(depthtex1, uv).r).z - middle.z;
                if (depth > 0.0) {
                    after = middle;
                    gap = depth;
                    hit = uv;
                } else {
                    before = middle;
                }
            }
            // A ray that only passed behind something nearer is still far behind it here, and goes on.
            if (gap < 0.4 + 0.02 * length(after)) {
                // Reflections fade towards the screen's edges, where there is nothing left to show.
                vec2 border = smoothstep(vec2(0.0), vec2(0.12), hit) * (1.0 - smoothstep(vec2(0.88), vec2(1.0), hit));
                return border.x * border.y;
            }
        }
        inFront = behind <= 0.0;
        last = position;
        stride *= 1.13;
        position += direction * stride;
    }
    return 0.0;
}
#endif

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;
    float depth = texture2D(depthtex0, texCoord).r;
    vec3 position = viewPosition(texCoord, depth);

#ifdef WATER_SSR
    vec4 data = texture2D(colortex1, texCoord);
    if (abs(data.b - MAT_WATER) < 0.05 && isEyeInWater == 0) {
        vec3 surfaceNormal = mat3(gbufferModelView) * decodeWaterNormal(data.rg);
        vec3 view = normalize(position);
        vec3 reflected = reflect(view, surfaceNormal);
        float fresnel = waterFresnel(max(dot(-view, surfaceNormal), 0.0));

        vec2 hit;
        float found = traceReflection(position, reflected, hit);
        if (found > 0.0) {
            // The water was drawn mirroring the sky; swap that for what the ray found.
            vec3 worldReflected = mat3(gbufferModelViewInverse) * reflected;
            worldReflected.y = abs(worldReflected.y);
            vec3 mirror = skyGradient(worldReflected) * smoothstep(0.15, 0.85, data.a);
            color += (texture2D(colortex0, hit).rgb - mirror) * fresnel * found * (1.0 - fogAmount(mat3(gbufferModelViewInverse) * position));
            color = max(color, vec3(0.0));
        }
    }
#endif

#if defined VOLUMETRIC_LIGHT && defined SHADOWS && !defined NETHER
    if (hasSkylight == 1 && isEyeInWater == 0) {
        vec3 playerPos = mat3(gbufferModelViewInverse) * position;
        float reach = min(length(playerPos), 96.0);
        vec3 direction = normalize(playerPos);
        float stride = reach / float(VL_SAMPLES);
        float start = pixelNoise(gl_FragCoord.xy);

        float lit = 0.0;
        for (int i = 0; i < VL_SAMPLES; i++) {
            vec3 p = gbufferModelViewInverse[3].xyz + direction * stride * (float(i) + start);
            vec3 clip = (shadowProjection * (shadowModelView * vec4(p, 1.0))).xyz;
            vec3 s = distortShadow(clip) * 0.5 + 0.5;
            lit += step(s.z - 0.0002, texture2D(shadowtex1, s.xy).r);
        }
        lit /= float(VL_SAMPLES);

        // Light scatters mostly forwards, so the shafts show when looking towards the sun.
        float towards = max(dot(normalize(position), normalize(shadowLightPosition)), 0.0);
        float phase = 0.25 + 0.75 * towards * towards * towards;
        float outdoors = float(eyeBrightnessSmooth.y) / 240.0;
        color += lightColor() * lit * phase * (reach / 96.0) * 0.058 * (1.0 - rainStrength) * (0.3 + 0.7 * outdoors);
    }
#endif

    gl_FragData[0] = vec4(color, 1.0);
}
