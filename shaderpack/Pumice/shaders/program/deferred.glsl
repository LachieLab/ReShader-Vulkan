/*
    Pumice - deferred

    Runs once the solid world is drawn: puts fog on it, paints the sky behind it and, optionally, darkens creases.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D depthtex0;

uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelViewInverse;
uniform vec3 sunPosition;
uniform float aspectRatio;
uniform float far;
uniform float fogStart;
uniform float fogEnd;
uniform float blindness;
uniform float darknessFactor;
uniform int isEyeInWater;
uniform int hasSkylight;
uniform ivec2 eyeBrightnessSmooth;
uniform sampler2D colortex7;
uniform vec3 cameraPosition;
uniform float cloudTime;
uniform float cloudHeight;
uniform float rainStrength;
uniform float reshaderClouds; // 0 where the game draws none: switched off, or another mod draws them

#include "/lib/sky.glsl"
#include "/lib/fog.glsl"
#include "/lib/clouds.glsl"

vec3 viewPosition(vec2 uv, float depth) {
    vec4 p = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

#ifdef SSAO
float ambientOcclusion(vec3 position, vec3 surfaceNormal) {
    const int SAMPLES = 6;
    const float RADIUS = 0.9;

    float reach = RADIUS * gbufferProjection[1][1] * 0.5 / -position.z;
    float angle = pixelNoise(gl_FragCoord.xy) * 2.0 * PI;
    float sum = 0.0;
    for (int i = 0; i < SAMPLES; i++) {
        float a = angle + float(i) * 2.39996;
        float r = sqrt((float(i) + 0.5) / float(SAMPLES)) * reach;
        vec2 uv = texCoord + vec2(cos(a) / aspectRatio, sin(a)) * r;
        vec3 delta = viewPosition(uv, texture2D(depthtex0, uv).r) - position;
        float lengthSq = dot(delta, delta);
        // Whatever rises above the surface nearby blocks part of the sky.
        sum += max(dot(delta, surfaceNormal) + 0.02 * position.z, 0.0) / (lengthSq + 0.02) * step(lengthSq, RADIUS * RADIUS * 4.0);
    }
    return clamp(1.0 - sum / float(SAMPLES) * RADIUS * 0.75, 0.0, 1.0);
}
#endif

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;
    float depth = texture2D(depthtex0, texCoord).r;

    if (depth >= 1.0) {
        vec3 position = viewPosition(texCoord, 1.0);
        vec3 direction = normalize(mat3(gbufferModelViewInverse) * position);

        // The game drew the sun, moon and stars on black; the sky goes behind them.
        #ifdef END
            // Stars, one in every few hundred cells of the sky.
            vec3 cell = floor(direction * 110.0);
            float star = fract(sin(dot(cell, vec3(12.99, 78.23, 37.72))) * 43758.5453);
            float middle = length(direction * 110.0 - cell - 0.5);
            vec3 sky = skyGradient(direction) + color;
            sky += vec3(0.75, 0.62, 1.0) * step(0.994, star) * (1.0 - smoothstep(0.05, 0.35, middle)) * smoothstep(0.0, 0.3, direction.y);
        #else
            vec3 sky = skyGradient(direction) + color * smoothstep(-0.03, 0.1, direction.y);
        #endif
        if (isEyeInWater == 1) sky = mix(sky, underwaterColor(direction), 0.55);
        else if (isEyeInWater != 0) sky = pumiceFog * (isEyeInWater == 2 ? 2.0 : 1.0);
        color = sky * (1.0 - max(blindness, darknessFactor));
    }
#if defined SSAO || !defined NETHER
    else {
        vec4 data = texture2D(colortex1, texCoord);
        vec3 position = viewPosition(texCoord, depth);
        vec3 playerPos = (gbufferModelViewInverse * vec4(position, 1.0)).xyz;
    #ifdef SSAO
        if ((data.b > MAT_DRY - 0.05 && data.b < MAT_SOLID + 0.05) || abs(data.b - MAT_PLANT) < 0.05) {
            // Fog hides the detail anyway.
            color *= mix(1.0, ambientOcclusion(position, decodeNormal(data.rg)), 0.8 * (1.0 - fogAmount(playerPos)));
        }
    #endif
    #ifndef NETHER
        // The fog on solid blocks (see FOG_LATER). Everything else, creatures, water and the hand, has its own already.
        if (data.b > MAT_SOLID - 0.05 && abs(data.b - MAT_HAND) > 0.05) {
            if (hasSkylight == 1) fogOpen = max(smoothstep(0.0, 0.5, data.a), smoothstep(0.0, 0.5, float(eyeBrightnessSmooth.y) / 240.0));
            color = applyFog(color, playerPos);
        }
    #endif
    }
#endif

#if !defined NETHER && !defined END
    if (reshaderClouds > 0.5 && hasSkylight == 1 && isEyeInWater == 0) {
        vec3 place = mat3(gbufferModelViewInverse) * viewPosition(texCoord, min(depth, 0.99999));
        vec4 cloud = cloudsAt(normalize(place), depth >= 1.0 ? 1.0e6 : length(place));
        color = mix(color, cloud.rgb, cloud.a * (1.0 - max(blindness, darknessFactor)));
    }
#endif

    gl_FragData[0] = vec4(color, 1.0);
    // Water looks up here what lies behind it.
    gl_FragData[1] = vec4(color, 1.0);
}
