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
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float viewWidth;
uniform float viewHeight;
#ifdef WATER_MIRROR
// Distant land as a level of water mirrors it, also what is not on screen, and how far that level is above the camera.
uniform sampler2D reshaderMirror;
uniform float reshaderMirrorLevel;
#endif
uniform float pumiceWet; // how wet the ground is, where it rains rather than snows

#include "/lib/sky.glsl"
#include "/lib/fog.glsl"
#include "/lib/shadow.glsl"
#include "/lib/puddles.glsl"

vec3 viewPosition(vec2 uv, float depth) {
    vec4 p = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

#include "/lib/trace.glsl"

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;
    float depth = texture2D(depthtex0, texCoord).r;
    vec3 position = viewPosition(texCoord, depth);

    vec4 data = texture2D(colortex1, texCoord);
#ifdef WATER_SSR
    if (abs(data.b - MAT_WATER) < 0.05 && isEyeInWater == 0) {
        vec3 surfaceNormal = mat3(gbufferModelView) * decodeWaterNormal(data.rg);
        vec3 view = normalize(position);
        vec3 reflected = reflect(view, surfaceNormal);
        float fresnel = waterFresnel(max(dot(-view, surfaceNormal), 0.0));

        vec2 hit;
        float found = traceReflection(position, reflected, 32, 1.13, hit);
        vec3 seen = found > 0.0 ? texture2D(colortex0, hit).rgb : vec3(0.0);
        vec3 worldReflected = mat3(gbufferModelViewInverse) * reflected;
#ifdef WATER_MIRROR
        vec3 playerPos = mat3(gbufferModelViewInverse) * position;
        float onLevel = 1.0 - smoothstep(0.2, 0.5, abs(playerPos.y - reshaderMirrorLevel));
        if (found < 1.0 && onLevel > 0.0 && worldReflected.y > 0.0) {
            // Where the camera's mirror image below the water sees what lies that way: for calm water, where the water itself is on screen.
            vec4 clip = gbufferProjection * vec4(mat3(gbufferModelView) * (worldReflected * vec3(1.0, -1.0, 1.0)) * 4096.0, 1.0);
            vec2 at = clip.xy / clip.w * 0.5 + 0.5;
            if (clip.w > 0.0 && at == clamp(at, 0.0, 1.0)) {
                // The picture is small and counted from the right. Its texels are mixed by hand, leaving out the empty ones:
                // mixed as they are, the edge of the land would be dark, and the fog there wrong.
                vec2 size = vec2(textureSize(reshaderMirror, 0));
                vec2 texel = vec2(1.0 - at.x, at.y) * size - 0.5;
                ivec2 corner = ivec2(floor(texel));
                vec2 part = texel - vec2(corner);
                vec4 land = vec4(0.0);
                float filled = 0.0;
                for (int i = 0; i < 4; i++) {
                    ivec2 to = ivec2(i & 1, i >> 1);
                    vec4 one = texture2D(reshaderMirror, (vec2(clamp(corner + to, ivec2(0), ivec2(size) - 1)) + 0.5) / size);
                    float weight = (to.x == 1 ? part.x : 1.0 - part.x) * (to.y == 1 ? part.y : 1.0 - part.y) * step(0.5, one.a);
                    land += one * weight;
                    filled += weight;
                }
                if (filled > 0.01) {
                    land /= filled;
                    vec3 there = normalize(worldReflected) * land.a;
                    vec3 far = applyFog(toLinear(land.rgb) * MIRROR_LIGHT, there);
                    float sure = onLevel * (1.0 - found) * smoothstep(0.0, 0.6, filled);
                    seen = mix(seen, far, sure / max(found + sure, 0.001));
                    found += sure;
                }
            }
        }
#endif
        if (found > 0.0) {
            // The water was drawn mirroring the sky; swap that for what the ray found.
            worldReflected.y = abs(worldReflected.y);
            vec3 mirror = skyGradient(worldReflected) * smoothstep(0.15, 0.85, data.a);
            color += (seen - mirror) * fresnel * found * (1.0 - fogAmount(mat3(gbufferModelViewInverse) * position));
            color = max(color, vec3(0.0));
        }
    }
#endif

#if defined RAIN_PUDDLES && !defined NETHER && !defined END
    if (pumiceWet > 0.01 && abs(data.b - MAT_SOLID) < 0.05 && isEyeInWater == 0 && data.a > 0.9) {
        vec3 up = mat3(gbufferModelViewInverse) * decodeNormal(data.rg);
        if (up.y > 0.99) {
            vec3 away = mat3(gbufferModelViewInverse) * position;
            float dist = length(away);
            // The spots are for the ground close by: far off they would only flicker.
            vec2 place = (gbufferModelViewInverse[3].xyz + away + cameraPosition).xz;
            float open = pumiceWet * smoothstep(0.9, 0.96, data.a);
            vec2 spot = puddleAt(place, open) * (1.0 - smoothstep(70.0, 130.0, dist));
            float puddle = spot.x;
            float clear = 1.0 - fogAmount(away);
            // Wet ground is darker, and under water darker still.
            color *= mix(1.0, mix(mix(0.80, 0.56, spot.y), 0.42, puddle), open * clear);
            if (puddle > 0.0) {
                vec3 surface = puddleNormal(place, dist);
                vec3 view = away / dist;
                vec3 reflected = reflect(view, surface);
                reflected.y = abs(reflected.y);
                vec3 mirror = skyGradient(reflected);
                vec2 hit;
                // A puddle shows a blurred picture, so a few long steps will do to find it, and what they
                // miss is lost in the blur.
                float found = traceReflection(position, mat3(gbufferModelView) * reflected, 14, 1.4, hit);
                if (found > 0.0) {
                    vec2 spread = vec2(viewHeight / viewWidth, 1.0) * (0.006 + 0.05 * distance(hit, texCoord));
                    vec3 seen = texture2D(colortex0, hit).rgb * 2.0;
                    for (int i = 0; i < 4; i++) {
                        vec2 side = vec2(i < 2 ? 1.0 : -1.0, (i & 1) == 0 ? 1.0 : -1.0);
                        seen += texture2D(colortex0, hit + side * spread * 0.7).rgb;
                        seen += texture2D(colortex0, hit + (i < 2 ? vec2(side.x, 0.0) : vec2(0.0, side.y)) * spread * 0.45).rgb * 1.5;
                    }
                    mirror = mix(mirror, seen / 12.0, found);
                }
                float facing = max(dot(-view, surface), 0.0);
                color = mix(color, mirror, (0.08 + 0.92 * pow(1.0 - facing, 2.2)) * puddle * clear);
            }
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
