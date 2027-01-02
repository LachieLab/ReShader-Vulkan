/*
    Pumice - geometry programs

    One source for all gbuffers programs. The file that includes it names the program with a GB_
    define and the stage with VSH or FSH. Everything is lit here, so the later full-screen
    programs only add the sky, reflections and image effects.
*/

// For the shadow lookup; ReShader has it anyway.
#extension GL_ARB_texture_gather : enable

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

#if defined GB_TERRAIN || defined GB_WATER || defined GB_BLOCK || defined GB_ENTITIES || defined GB_HAND
    #define LIT_FULL
#endif
#if defined GB_TEXTURED || defined GB_CLOUDS || defined GB_WEATHER
    #define LIT_SIMPLE
#endif
// The fog on solid blocks is left to the deferred program, which works it out once for every pixel that is seen; here it would be
// worked out for all that lies hidden behind it as well. In the Nether glowing blocks shine through it, so there it stays here.
#if defined GB_TERRAIN && !defined NETHER
    #define FOG_LATER
#endif
#if defined GB_TERRAIN || defined GB_WATER
    #define HAS_BLOCK_ID
    #if defined CHUNK_FADE && defined IRIS_FEATURE_FADE_VARIABLE
        #define FADES_IN
    #endif
#endif

// ================================================================= vertex stage
#ifdef VSH

out vec2 texCoord;
out vec2 lmCoord;
out vec4 glColor;
out vec3 normal;
out vec3 viewPos;
flat out float blockId;
#ifdef FADES_IN
    flat out float chunkFade;
#endif

uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float rainStrength;

#ifdef HAS_BLOCK_ID
    attribute vec4 mc_Entity;
    attribute vec4 mc_midTexCoord;
    #include "/lib/waving.glsl"
#endif

void main() {
    texCoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmCoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glColor = gl_Color;
    normal = normalize(gl_NormalMatrix * gl_Normal);
    blockId = 0.0;

    vec4 position = gl_ModelViewMatrix * gl_Vertex;

#ifdef HAS_BLOCK_ID
    blockId = mc_Entity.x;
    // The upper vertices of a block's texture are the ones that move.
    bool top = gl_MultiTexCoord0.t < mc_midTexCoord.t;
    // Down between the stalks of short plants it is darker.
    if (blockId > 10000.5 && blockId < 10001.5 && !top) glColor.rgb *= 0.62;
    #if defined WAVING_PLANTS || defined WAVING_LEAVES
        if (blockId > 10000.5 && blockId < 10004.5) {
            vec3 worldPos = (gbufferModelViewInverse * position).xyz + cameraPosition;
            vec3 offset = waveOffset(worldPos, blockId, top);
            position.xyz += mat3(gbufferModelView) * offset;
        }
    #endif
#endif

#ifdef FADES_IN
    // From nought, for a chunk that has just been built, to one. Less than nought: nothing is known of it.
    chunkFade = mc_chunkFade < 0.0 ? 1.0 : mc_chunkFade;
#endif

    viewPos = position.xyz;
    gl_Position = gl_ProjectionMatrix * position;
}

#endif

// ================================================================= fragment stage
#ifdef FSH

in vec2 texCoord;
in vec2 lmCoord;
in vec4 glColor;
in vec3 normal;
in vec3 viewPos;
flat in float blockId;
#ifdef FADES_IN
    flat in float chunkFade;
#endif

uniform sampler2D gtexture;

uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjectionInverse;
uniform mat4 shadowModelView;
uniform mat4 shadowProjection;
uniform vec3 sunPosition;
uniform vec3 shadowLightPosition;
uniform vec3 cameraPosition;
uniform vec4 entityColor;
uniform float rainStrength;
uniform float far;
uniform float fogStart;
uniform float fogEnd;
uniform float blindness;
uniform float darknessFactor;
uniform float nightVision;
uniform float frameTimeCounter;
uniform float viewWidth;
uniform float viewHeight;
uniform float alphaTestRef;
uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
uniform int hasSkylight;
uniform int heldBlockLightValue;
uniform int heldBlockLightValue2;
uniform int renderStage;

#ifdef LIT_FULL
    uniform sampler2D shadowtex0;
    uniform sampler2D shadowtex1;
    uniform sampler2D shadowcolor0;
    #define SHADOW_LOOKUP
#endif
#ifdef GB_WATER
    uniform sampler2D depthtex1;
    uniform sampler2D colortex6;
#endif

#include "/lib/sky.glsl"
#include "/lib/fog.glsl"
#include "/lib/shadow.glsl"

#ifdef NETHER
    // How much of what is drawn is lava, fire or the like.
    float burning = 0.0;
    float burningLava = 0.0;
#endif

// The light map coordinates as block light and sky light, 0 to 1.
vec2 lightLevels() {
    return clamp((lmCoord - 1.0 / 32.0) * (32.0 / 30.0), 0.0, 1.0);
}

#if defined COLORED_LIGHT && (defined LIT_FULL || defined LIT_SIMPLE)
    uniform sampler2D colortex5;
    uniform vec3 cameraPositionFract;
    uniform ivec3 cameraPositionInt;
    uniform ivec3 previousCameraPositionInt;
    #define LIGHT_LOOKUP

    vec3 gridAt(vec2 xz, float layer) {
        return texture2D(colortex5, (xz + vec2(mod(layer, 8.0), floor(layer / 8.0)) * vec2(GRID_SIZE.xz)) / vec2(512.0, 256.0)).rgb;
    }
#endif

#if defined LIGHT_SHEEN && defined LIGHT_LOOKUP
    // What a surface that is looked along throws back of the lights around it. The mirrored ray is followed through the
    // grid of remembered lights, where colour gets weaker with every block from a light: so the nearer the ray comes
    // to one, the more there is. It is soft, as on rough stone, and knows of lights that are out of view.
    vec3 lightSheen(vec3 spot, vec3 ray) {
        vec3 size = vec3(GRID_SIZE);
        vec3 from = spot + cameraPositionFract + vec3(cameraPositionInt - previousCameraPositionInt) + size * 0.5;
        vec3 best = vec3(0.0);
        float most = 0.0;
        float way = 0.5;
        for (int i = 0; i < 10; i++) {
            vec3 at = from + ray * way;
            if (any(lessThan(at, vec3(1.0))) || any(greaterThan(at, size - 1.0))) break;
            // Light in the grid falls off block by block, which shows as steps in a streak. So it is read
            // at four spots round the ray, and their mean has none.
            vec3 seen = vec3(0.0);
            for (int j = 0; j < 4; j++) {
                vec3 near = at + vec3(j < 2 ? 0.62 : -0.62, (j & 1) == 0 ? 0.3 : -0.3, j == 0 || j == 3 ? 0.62 : -0.62);
                float layer = near.y - 0.5;
                seen += mix(gridAt(near.xz, floor(layer)), gridAt(near.xz, floor(layer) + 1.0), fract(layer));
            }
            seen *= 0.25;
            float amount = max(seen.r, max(seen.g, seen.b));
            // Further off the streak is wider and weaker.
            float shine = pow(amount, 6.0 / (1.0 + way * 0.06)) / (1.0 + way * 0.07);
            // The nearest light says how much, all of them which colour, so that two colours meet without an edge.
            best += seen * seen * shine;
            most = max(most, shine);
            way += 0.7 + way * 0.24;
        }
        return best / max(max(best.r, max(best.g, best.b)), 1.0e-5) * most;
    }
#endif

// The light of blocks at a spot half a block off the surface there.
vec3 blockLightColor(float level, vec3 spot) {
    // Most of what is seen by day has none.
    if (level <= 0.0) return vec3(0.0);
    vec3 tint = mix(vec3(1.0, 0.82, 0.70), vec3(1.0, 0.39, 0.20), clamp(BLOCKLIGHT_WARMTH * 0.6, 0.0, 1.0));
#ifdef LIGHT_LOOKUP
    // The colour the remembered lights around this spot have: the grid of the last frame, which
    // lies around where the camera was then.
    vec3 size = vec3(GRID_SIZE);
    vec3 at = spot + cameraPositionFract + vec3(cameraPositionInt - previousCameraPositionInt) + size * 0.5;
    vec3 inside = min(at, size - at);
    float edge = min(inside.x, min(inside.y, inside.z));
    if (level > 0.0 && edge > 0.5) {
        vec2 xz = clamp(at.xz, vec2(0.5), size.xz - 0.5);
        float layer = clamp(at.y - 0.5, 0.0, size.y - 1.0);
        vec3 seen = mix(gridAt(xz, floor(layer)), gridAt(xz, min(floor(layer) + 1.0, size.y - 1.0)), fract(layer));
        float amount = max(seen.r, max(seen.g, seen.b));
        vec3 hue = seen / max(amount, 1.0e-6);
        // A warm light - more red than green, more green than blue - leaves the warm colour as it is.
        // Any other replaces it, at about the same brightness; the brightest texels of a light are
        // pale, and squared the colour is the one the light is known by.
        float other = max(smoothstep(0.6, 0.95, hue.b / max(hue.g, 1.0e-3)), smoothstep(-0.12, 0.25, hue.g - hue.r));
        hue *= hue;
        hue *= luma(tint) / max(luma(hue), 0.2);
        tint = mix(tint, hue, other * COLORED_LIGHT_STRENGTH * smoothstep(0.03, 0.6, amount) * smoothstep(0.5, 4.0, edge));
    }
#endif
    // Bright close to a light and falling away quickly, so a light makes a pool rather than an evenly lit room.
    float square = level * level;
    float strength = square * square * square * 2.3 + square * 0.08 + level * 0.015;
    // Right beside a light it levels off, so what stands there is lit softly rather than burnt out.
    return tint * strength / (1.0 + 0.45 * strength);
}

// The game shades the faces of a block by direction; with a pack that is left to the shaders.
float faceShade(vec3 worldNormal) {
    return 0.76 + 0.12 * abs(worldNormal.z) + (worldNormal.y > 0.0 ? 0.24 : -0.06) * abs(worldNormal.y);
}

// Block light comes mostly from low down and near by: it fills the floor, and ceilings and overhangs get less of it.
float blockShade(vec3 worldNormal) {
    return 0.80 + (worldNormal.y > 0.0 ? 0.20 : -0.22) * abs(worldNormal.y);
}

vec3 minimumLight() {
    return vec3(0.008, 0.0085, 0.01) * MIN_LIGHT + vec3(0.30) * nightVision;
}

#ifdef GB_WATER
// Height of the water surface around a point; only its slope is used. Two layers of ripples drift across
// each other, so the surface stays nearly flat and never repeats.
float waterHeight(vec2 p) {
    float t = frameTimeCounter;
    float h = bumps(p * vec2(0.55, 0.9) + vec2(t * 0.35, t * 0.22));
    h += bumps(p * vec2(1.5, 2.1) + vec2(-t * 0.5, t * 0.38)) * 0.4;
    return h;
}

vec3 waterNormal(vec2 p) {
    const float e = 0.1;
    float h = waterHeight(p);
    float dx = waterHeight(p + vec2(e, 0.0)) - h;
    float dz = waterHeight(p + vec2(0.0, e)) - h;
    return normalize(vec3(-dx, e / WAVE_SLOPE, -dz));
}

float viewDepth(float depth) {
    vec4 p = gbufferProjectionInverse * vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
    return -p.z / p.w;
}
#endif

void main() {
    vec3 playerPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;

// ----------------------------------------------------------------- sky
#if defined GB_SKYBASIC
    // The sky itself is painted by the deferred program; only the stars are taken from the game.
    #ifndef END
        if (renderStage != MC_RENDER_STAGE_STARS) discard;
    #endif
    vec4 color = vec4(toLinear(glColor.rgb) * glColor.a * 1.6, 1.0);

#elif defined GB_SKYTEXTURED
    vec4 color = texture2D(gtexture, texCoord) * glColor;
    #ifdef END
        // The End's sky is a dim texture all around.
        color.rgb = toLinear(color.rgb) * 2.4;
    #else
        color.rgb = toLinear(color.rgb) * (renderStage == MC_RENDER_STAGE_SUN ? 7.0 : 1.6) * (1.0 - rainStrength);
    #endif

// ----------------------------------------------------------------- unlit
#elif defined GB_BASIC
    vec4 color = vec4(toLinear(glColor.rgb), glColor.a);

#elif defined GB_EMISSIVE
    vec4 color = texture2D(gtexture, texCoord) * glColor;
    if (color.a < alphaTestRef) discard;
    color.rgb = toLinear(color.rgb) * 2.2;

#elif defined GB_LIGHTNING
    vec4 color = vec4(toLinear(glColor.rgb) * 6.0, glColor.a);

#elif defined GB_GLINT
    vec4 color = texture2D(gtexture, texCoord) * glColor;
    color.rgb = toLinear(color.rgb);

#elif defined GB_DAMAGEDBLOCK
    // Drawn with a multiplying blend; the texture is used as it is.
    vec4 color = texture2D(gtexture, texCoord) * glColor;
    if (color.a < 0.1) discard;

// ----------------------------------------------------------------- lit without shadows
#elif defined LIT_SIMPLE
    vec4 color = texture2D(gtexture, texCoord) * glColor;
    if (color.a < max(alphaTestRef, 0.004)) discard;
    #ifdef GB_CLOUDS
        vec2 levels = vec2(0.0, 1.0);
    #else
        vec2 levels = lightLevels();
    #endif
    float sky = skyAccess(levels.y);
    vec3 light = skyLightColor() * sky + lightColor() * sky * 0.52 + blockLightColor(levels.x, playerPos) + minimumLight();
    #ifdef GB_WEATHER
        // Rain and snow take the colour of the light rather than the texture's strong blue.
        color.rgb = mix(vec3(luma(color.rgb)), color.rgb, 0.3);
        light *= 0.9;
        color.a *= 0.55;
    #endif
    color.rgb = toLinear(color.rgb) * light;
    if (hasSkylight == 1) fogOpen = max(smoothstep(0.0, 0.5, levels.y), smoothstep(0.0, 0.5, float(eyeBrightnessSmooth.y) / 240.0));
    color.rgb = applyFog(color.rgb, playerPos);

// ----------------------------------------------------------------- lit with shadows
#elif defined LIT_FULL
    vec4 texel = texture2D(gtexture, texCoord);
    vec4 color = texel * glColor;
    #ifdef GB_ENTITIES
        color.rgb = mix(color.rgb, entityColor.rgb, entityColor.a);
    #endif
    // For solid blocks the reference is nought and there is nothing to discard. Said like this, a loader that
    // knows it beforehand leaves the discard out, and the graphics card can drop what is hidden unshaded.
    if (alphaTestRef > 0.0 && color.a < alphaTestRef) discard;
    #if defined GB_TERRAIN && LEAF_TRANSPARENCY > 0
        // Leaves are thinned out pixel by pixel, which needs no sorting and still writes depth.
        if (abs(blockId - float(ID_LEAVES)) < 0.5 && orderedPattern(gl_FragCoord.xy) < float(LEAF_TRANSPARENCY) * 0.01) discard;
    #endif

    vec3 albedo = toLinear(color.rgb);
    #if defined GB_TERRAIN && TEXTURE_SOFTNESS > 0
        // The texels of a block come closer to the brightness of its whole texture, which is its smallest mipmap.
        // They keep their own colours. What has holes is left alone: its mipmap is part hole.
        vec4 whole = texture2DLod(gtexture, texCoord, 4.0);
        if (whole.a > 0.95) {
            float ratio = (luma(whole.rgb) + 0.02) / (luma(texel.rgb) + 0.02);
            albedo *= pow(clamp(ratio, 0.25, 4.0), 2.2 * 0.01 * float(TEXTURE_SOFTNESS));
        }
    #endif
    vec2 levels = lightLevels();
    vec3 surfaceNormal = normal;
    vec3 worldNormal = mat3(gbufferModelViewInverse) * normal;
    vec3 lightDir = shadowLightPosition * 0.01;
    float dist = length(viewPos);
    float material = MAT_SOLID;

    #ifdef HANDHELD_LIGHT
        // A held light reaches about half as far as the same block would when placed.
        float held = float(max(heldBlockLightValue, heldBlockLightValue2));
        levels.x = max(levels.x, clamp((held - dist * 1.8) / 15.0, 0.0, 1.0) * 0.95);
    #endif

    bool water = false;
    bool foliage = false;
    #ifdef HAS_BLOCK_ID
        water = abs(blockId - float(ID_WATER)) < 0.5;
        foliage = blockId > 10000.5 && blockId < 10004.5;
    #endif

    #ifdef GB_WATER
        if (water) {
            material = MAT_WATER;
            #ifdef WATER_WAVES
                if (worldNormal.y > 0.7) {
                    vec3 wave = waterNormal(playerPos.xz + cameraPosition.xz);
                    // Calm the waves in the distance, where they would only shimmer.
                    wave = normalize(mix(wave, vec3(0.0, 1.0, 0.0), smoothstep(16.0, 80.0, dist)));
                    worldNormal = wave;
                    surfaceNormal = normalize(mat3(gbufferModelView) * wave);
                }
            #endif
        }
    #endif

    // No puddles on leaves and plants, on creatures and on things.
    #if defined GB_ENTITIES || defined GB_BLOCK
        material = MAT_DRY;
    #elif defined HAS_BLOCK_ID
        if (foliage) material = MAT_PLANT;
    #endif

    float ndl = max(dot(surfaceNormal, lightDir), 0.0);
    // Light passes through plants and leaves.
    float direct = foliage ? 0.83 : ndl;

    vec3 sun = lightColor();
    // Light passes through leaves, but the sides of a tree turned away from it lie in the tree's own shadow, where the shadow map no longer says so too.
    float beyond = 1.0;
    #ifdef HAS_BLOCK_ID
        if (abs(blockId - float(ID_LEAVES)) < 0.5) beyond = 0.85 * smoothstep(-0.1, 0.6, dot(surfaceNormal, lightDir));
    #endif
    // Where the sun does not shine on a side there is no shadow to look for: turned away from it, or it is not up.
    vec3 shadow = vec3(0.0);
    if ((direct > 0.0 || water) && sun.r > 0.0) shadow = shadowLight(playerPos, mat3(gbufferModelViewInverse) * normal, foliage ? 1.0 : ndl, levels.y, beyond);
    vec3 fromSky = skyLightColor() * skyAccess(levels.y);
    vec3 fromBlocks = blockLightColor(levels.x, playerPos + mat3(gbufferModelViewInverse) * normal * 0.5);
    #ifdef GB_HAND
        // Hands are close and pale, and with all of the light of a torch or the night they would outshine the world
        // behind them. By day, under the open sky, they are lit like everything else.
        float day = hasSkylight == 1 ? smoothstep(-0.1, 0.2, pumiceSunHeight) : 0.0;
        if (hasSkylight == 1) fromSky *= mix(HAND_LIGHT, 1.0, day);
        fromBlocks *= mix(HAND_LIGHT, 1.0, day * skyAccess(levels.y));
    #endif
    vec3 ambient = fromSky + fromBlocks + minimumLight();
    vec3 light = sun * shadow * direct + (fromSky + minimumLight()) * faceShade(worldNormal) + fromBlocks * blockShade(worldNormal);
    vec3 lit = albedo * light;

    #if defined LIGHT_SHEEN && defined LIGHT_LOOKUP && defined GB_TERRAIN
        if (!foliage && levels.x > 0.05) {
            vec3 view = playerPos / dist;
            float facing = max(dot(-view, worldNormal), 0.0);
            float sheen = (pow(1.0 - facing, 3.0) - 0.05) * smoothstep(0.15, 0.55, levels.x) * (1.0 - smoothstep(20.0, 30.0, dist));
            // In daylight it is not seen.
            if (hasSkylight == 1) sheen *= 1.0 - 0.9 * smoothstep(-0.1, 0.2, pumiceSunHeight) * skyAccess(levels.y);
            // It keeps some of the grain of the surface.
            if (sheen > 0.05) lit += lightSheen(playerPos + worldNormal * 0.5, reflect(view, worldNormal)) * sheen * (0.35 + 2.0 * luma(albedo)) * SHEEN;
        }
    #endif

    #ifdef GB_TERRAIN
        if (blockId > float(ID_LAVA) - 0.5 && blockId < float(ID_SEA_LANTERN) + 0.5) {
            bool glowstone = abs(blockId - float(ID_GLOWSTONE)) < 0.5;
            bool seaLantern = blockId > float(ID_SEA_LANTERN) - 0.5;
            float kind = glowstone ? float(ID_WARM) : seaLantern ? float(ID_EMISSIVE) : blockId;
            // Light sources glow by themselves, their brightest texels the most.
            float glow = kind < float(ID_CANDLE) - 0.5 || kind > float(ID_EMISSIVE) + 0.5 ? 1.0 : smoothstep(0.35, 0.8, luma(color.rgb));
            // The flame of a candle is told from its wax by being yellow.
            if (abs(kind - float(ID_CANDLE)) < 0.5) glow *= smoothstep(0.25, 0.45, color.r - color.b);
            float shine = SHINE;
            // Lava glows all over, but its bright veins far more than its crust.
            if (abs(kind - float(ID_LAVA)) < 0.5) shine *= mix(0.5, 1.9, smoothstep(0.38, 0.72, luma(color.rgb)));
            // Fire is thin: it burns less brightly than lava, and keeps its colour instead of turning white.
            if (abs(kind - float(ID_FIRE)) < 0.5) shine *= 0.55;
            #ifdef NETHER
                burning = glow;
                if (abs(kind - float(ID_LAVA)) < 0.5) burningLava = 1.0;
            #endif
            lit = mix(lit, albedo * shine, glow * min(EMISSIVE_STRENGTH * 4.0, 1.0));
            // Coloured light finds lights by these blocks. A warm one is known by its kind; of any other it takes
            // the colour from the texels that glow; a red or blue flame is bright in one channel only.
            if (abs(kind - float(ID_LAVA)) < 0.5) material = MAT_LAVA;
            else if (kind < float(ID_EMISSIVE) - 0.5) material = MAT_WARM;
            else material = max(glow, smoothstep(0.55, 0.85, max(color.r, max(color.g, color.b)))) > 0.5 ? MAT_LIGHT : MAT_LAMP;
            if (glowstone) material = MAT_GLOWSTONE;
            else if (seaLantern && material > MAT_LIGHT - 0.05) material = MAT_SEA_LANTERN;
        }
        #ifdef ORE_GLOW
            if (blockId > float(ID_ORE) - 0.5 && blockId < float(ID_NETHER_ORE) + 0.5) {
                // Only the mineral glows, not the rock around it: in stone and deepslate it is what
                // has colour or is far paler than any rock, in netherrack it is what is bright.
                float brightest = max(color.r, max(color.g, color.b));
                float dullest = min(color.r, min(color.g, color.b));
                float mineral = blockId < float(ID_ORE) + 0.5
                    ? max(smoothstep(0.16, 0.34, (brightest - dullest) / max(brightest, 1.0e-4)) * smoothstep(0.08, 0.25, brightest), smoothstep(0.62, 0.76, luma(color.rgb)))
                    : smoothstep(0.42, 0.66, luma(color.rgb));
                lit += albedo * mineral * ORE_GLOW_AMOUNT;
                // The bloom looks for it, to lay a halo around it (program/bloom.glsl).
                if (mineral > 0.5) material = MAT_ORE;
            }
        #endif
    #endif

    #ifdef GB_WATER
        if (water) {
            vec3 viewDir = normalize(playerPos);
            float fresnel = waterFresnel(max(dot(-viewDir, worldNormal), 0.0));
            if (isEyeInWater == 1) fresnel *= 0.3;

            // How much water lies behind this spot: along the line of sight, and straight down.
            float ground = viewDepth(texture2D(depthtex1, gl_FragCoord.xy / vec2(viewWidth, viewHeight)).r);
            float along = max(ground + viewPos.z, 0.0) * dist / max(-viewPos.z, 0.001);
            float amount = isEyeInWater == 1 ? 1.0 : 0.7 + along * (abs(viewDir.y) + 0.12) * WATER_OPACITY;

            // What shows through loses the colours the biome's water does not have, the more the deeper it lies.
            // Blending has one strength for all colours. It takes the strongest loss; what the other colours
            // keep of the scene is added from the copy the deferred program made.
            vec3 tint = waterHue(toLinear(glColor.rgb));
            vec3 hue = tint / max(tint.r, max(tint.g, max(tint.b, 0.001)));
            vec3 through = pow(mix(vec3(1.0), hue, 0.42) * vec3(0.94, 0.945, 0.925), vec3(min(amount, 40.0)));
            float least = min(through.r, min(through.g, through.b));
            vec3 kept = texture2D(colortex6, gl_FragCoord.xy / vec2(viewWidth, viewHeight)).rgb * (through - least);

            // The water itself: a pale film on the surface, streaked by the texture, and a dim colour from the deep.
            float deep = 1.0 - exp(-amount * 0.25);
            float streak = smoothstep(0.62, 0.95, texture2D(gtexture, texCoord).g);
            vec3 body = mix(vec3(luma(tint)), tint, 0.6) * vec3(0.13, 0.165, 0.16) * deep;
            body += sqrt(hue) * mix(0.15, 0.012, sqrt(deep)) + streak * mix(0.34, 0.05, sqrt(deep));
            if (isEyeInWater == 1) body *= 0.35;
            vec3 waterLight = sun * shadow * 0.35 + ambient;
            vec3 result = kept + body * waterLight;

            // A thin pale line where something stands in the water.
            #ifdef WATER_FOAM
                if (isEyeInWater == 0 && worldNormal.y > 0.7) {
                    float foam = (1.0 - smoothstep(0.05, 0.3, along)) * 0.45;
                    result = mix(result, 0.7 * waterLight, foam);
                    least *= 1.0 - foam;
                }
            #endif

            #ifdef WATER_REFLECTIONS
                vec3 reflected = reflect(viewDir, worldNormal);
                reflected.y = abs(reflected.y);
                vec3 mirror = skyGradient(reflected) * smoothstep(0.15, 0.85, levels.y);
                // The sun or moon glittering on the waves, most of all on the streaks.
                vec3 sunDir = mat3(gbufferModelViewInverse) * lightDir;
                float glitter = max(dot(reflected, sunDir), 0.0);
                mirror += sun * shadow * (pow(glitter, 40.0) * (0.12 + 1.6 * streak) + pow(glitter, 700.0) * 3.0);
                // The mirror image lies over the water and what shows through it, by the amount of fresnel;
                // the composite program counts on that when it puts the world into the image.
                result = mix(result, mirror, fresnel);
                least *= 1.0 - fresnel;
            #endif
            float opacity = max(1.0 - least, 0.02);
            result /= opacity;
            lit = result;
            color.a = opacity;
        }
    #endif

    #ifdef FADES_IN
        // A chunk that has just been built comes out of the fog; right by the player it is simply there.
        float shown = mix(1.0, chunkFade, smoothstep(12.0, 40.0, dist));
        if (shown < 1.0) lit = mix(fogColorAt(playerPos), lit, shown);
    #endif
    #ifndef FOG_LATER
        if (hasSkylight == 1) fogOpen = max(smoothstep(0.0, 0.5, levels.y), smoothstep(0.0, 0.5, float(eyeBrightnessSmooth.y) / 240.0));
    #endif
    #ifdef FOG_LATER
        color.rgb = lit;
    #else
        color.rgb = applyFog(lit, playerPos);
    #endif
    #ifdef NETHER
        // Lava and fire shine through the smoke, though not at the very end of the world.
        color.rgb = mix(color.rgb, lit, mix(0.5, 0.8, burningLava) * burning * (1.0 - smoothstep(0.7, 1.0, dist / far)));
    #endif
    #ifdef GB_HAND
        color.rgb = lit;
        material = MAT_HAND;
    #endif
    vec4 data = vec4(encodeNormal(surfaceNormal), material, levels.y);
    if (water) data.rg = encodeWaterNormal(worldNormal);
#endif

    gl_FragData[0] = color;
#ifdef LIT_FULL
    gl_FragData[1] = data;
#endif
}

#endif
