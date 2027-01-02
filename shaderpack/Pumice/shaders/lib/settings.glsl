/*
    Pumice - settings

    Every option of the pack is declared here, so each program sees the same values.
    The comment after a value lists the choices the options screen offers.
*/

// ---------------------------------------------------------------- Shadows

#define SHADOWS
#define SHADOW_FILTER 1 // [0 1 2]
#define COLORED_SHADOWS
#define ENTITY_SHADOWS

const int   shadowMapResolution     = 2048;  // [1024 1536 2048 3072 4096]
const float shadowDistance          = 192.0; // [64.0 96.0 128.0 160.0 192.0 256.0]
const float sunPathRotation         = 0.0;   // [-40.0 -30.0 -20.0 -10.0 0.0 10.0 20.0 30.0 40.0]
const float shadowDistanceRenderMul = 1.0;
const float shadowIntervalSize      = 2.0;
const bool  shadowHardwareFiltering = false;

// ---------------------------------------------------------------- Lighting

#define HANDHELD_LIGHT
#define COLORED_LIGHT
#define COLORED_LIGHT_STRENGTH 1.0 // [0.5 0.75 1.0]
#define BLOCKLIGHT_WARMTH 1.0 // [0.0 0.5 1.0 1.5]
#define EMISSIVE_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
//#define LIGHT_SHEEN
//#define ORE_GLOW
#define ORE_GLOW_LEVEL 3 // [1 2 3 4 5]
#define MIN_LIGHT 1.0 // [0.0 0.5 1.0 1.5 2.0 3.0]
//#define SSAO

// How long it takes for the ground to be half wet or half dry, in ticks.
const float wetnessHalflife = 200.0;
const float drynessHalflife = 900.0;

const float ambientOcclusionLevel = 1.0; // [0.0 0.25 0.5 0.75 1.0]

// ---------------------------------------------------------------- Atmosphere

#define FOG
#define FOG_DENSITY 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define HAZE_LEVEL 100 // [0 25 50 75 100 125 150 200 300]
#define CHUNK_FADE
//#define VOLUMETRIC_LIGHT
#define VL_SAMPLES 8 // [6 8 12 16]

// ---------------------------------------------------------------- Water

#define WATER_WAVES
#define WATER_REFLECTIONS
#define WATER_SSR
#define WATER_MIRROR
// How bright distant land lit as the game lights it is in this pack's light; not an option.
#define MIRROR_LIGHT 1.0
#define WATER_FOAM
#define RAIN_PUDDLES
#define WATER_OPACITY 1.0 // [0.5 0.75 1.0 1.25 1.5]

// How steep the ripples are; not an option.
#define WAVE_SLOPE 0.018

// ---------------------------------------------------------------- Plants

#define WAVING_PLANTS
#define WAVING_LEAVES
#define WAVING_SPEED 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define LEAF_TRANSPARENCY 0 // [0 25 50 75]

// ---------------------------------------------------------------- Image

#define BLOOM
#define BLOOM_STRENGTH 30 // [0 10 20 30 40 50 60 70 80 90 100 110 120 130 140 150 175 200 225 250 275 300 350 400]
#define GLOW_THRESHOLD 1.6 // [0.6 0.8 1.0 1.3 1.6 2.0 2.5 3.0 4.0]
#define ANTI_ALIASING 2 // [0 1 2 3 4]
#define AA_SENSITIVITY 2 // [1 2 3]
#define AA_TEXTURE_SMOOTHING 2 // [0 1 2 3]
#define TEXTURE_SOFTNESS 40 // [0 10 20 30 40 50 60 70 80]
#define SHARPENING 0 // [0 1 2 3 4]
#define EXPOSURE 1.0 // [0.7 0.8 0.9 1.0 1.1 1.2 1.3 1.5]
#define SATURATION 1.05 // [0.8 0.9 1.0 1.05 1.1 1.2 1.3]
#define CONTRAST 1.0 // [0.9 0.95 1.0 1.05 1.1 1.2]
#define VIGNETTE 0.25 // [0.0 0.15 0.25 0.35 0.5]

// ---------------------------------------------------------------- Buffers
/*
    colortex0  scene colour, linear and unclamped
    colortex1  rg: normal, b: material, a: sky light
    colortex2  bloom work area
    colortex3  the image as the display shows it, from the last composite program to the final one
    colortex4  coloured light: the lights in view, in its lower left corner
    colortex5  coloured light: the grid of remembered lights, 512 by 256, kept from frame to frame
    colortex6  the solid scene, for water to look through

const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA8;
const int colortex2Format = R11F_G11F_B10F;
const int colortex3Format = RGB10_A2;
const int colortex4Format = RGBA16F;
const int colortex5Format = RGBA16F;
const int colortex6Format = R11F_G11F_B10F;
const int shadowcolor0Format = RGBA8;

const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 1.0);
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const bool colortex2Clear = false;
const bool colortex3Clear = false;
const bool colortex5Clear = false;
const bool colortex6Clear = false;
const bool shadowcolor0Nearest = false;
const bool shadowtex0Nearest = true;
const bool shadowtex1Nearest = true;
*/

// Materials written to colortex1.b
#define MAT_NONE   0.0
#define MAT_DRY    0.1
#define MAT_SOLID  0.2
#define MAT_LAMP   0.3
#define MAT_LIGHT  0.4
#define MAT_WARM   0.5
#define MAT_WATER  0.6
#define MAT_LAVA   0.7
#define MAT_HAND   0.8
#define MAT_PLANT  0.9
#define MAT_ORE    1.0
// A light and a warm light to everything but the bloom, which knows them apart.
#define MAT_SEA_LANTERN 0.43
#define MAT_GLOWSTONE   0.47

// Block ids from block.properties
#define ID_PLANT      10001
#define ID_TALL_PLANT 10002
#define ID_LEAVES     10003
#define ID_HANGING    10004
#define ID_WATER      10010
#define ID_LAVA       10011
#define ID_FIRE       10012
#define ID_CANDLE     10018
#define ID_WARM       10019
#define ID_EMISSIVE   10020
#define ID_SOUL_FIRE  10021
#define ID_GLOWSTONE  10022
#define ID_SEA_LANTERN 10023
#define ID_ORE        10030
#define ID_NETHER_ORE 10031

// ---------------------------------------------------------------- Values worked out from the options

// Coloured light: the grid of cells around the player in which lights are remembered, and how much
// of a light's colour is left one block further on.
#define LIGHT_TILE 0.125
#define GRID_SIZE ivec3(64, 32, 64)
#define GRID_FADE 0.9

// The colour kept in the grid for lights that are warm by their kind (ID_WARM, candles, fire, lava).
#define WARM_LIGHT vec3(1.0, 0.6, 0.2)

// How much of the light of blocks and of the night sky reaches the player's hands.
#define HAND_LIGHT 0.4

// How strong the light is that a surface throws back.
#define SHEEN 3.2

// How much of the bloom is added to the image: the slider is in percent.
#define BLOOM_AMOUNT (float(BLOOM_STRENGTH) * 0.01)

// How much light an ore gives off by itself, by level.
#if ORE_GLOW_LEVEL == 1
    #define ORE_GLOW_AMOUNT 0.25
#elif ORE_GLOW_LEVEL == 2
    #define ORE_GLOW_AMOUNT 0.6
#elif ORE_GLOW_LEVEL == 3
    #define ORE_GLOW_AMOUNT 1.1
#elif ORE_GLOW_LEVEL == 4
    #define ORE_GLOW_AMOUNT 1.8
#else
    #define ORE_GLOW_AMOUNT 2.8
#endif

// How much brighter than lit by full light a light block is.
#define SHINE (1.0 + 2.2 * EMISSIVE_STRENGTH)

// The halos of lava, glowstone and sea lanterns: their colour, and how strong. They do not go by Glow Strength.
#define LAVA_HALO (vec3(1.0, 0.15, 0.03) * 4.0)
#define GLOWSTONE_HALO (vec3(1.0, 0.72, 0.38) * 11.0)
#define SEA_LANTERN_HALO (vec3(0.84, 1.0, 0.84) * 25.0)

// How bright an ore is to the bloom: the halo around it. By the root, or the highest level is a flat disc of fog.
#define ORE_HALO (0.9 * sqrt(ORE_GLOW_AMOUNT))

// How far the edge smoothing follows an edge: more steps find the ends of longer, shallower stairs.
#if ANTI_ALIASING == 1
    #define AA_STEPS 3
#elif ANTI_ALIASING == 2
    #define AA_STEPS 6
#elif ANTI_ALIASING == 3
    #define AA_STEPS 10
#else
    #define AA_STEPS 16
#endif

// The contrast a pixel needs before it counts as lying on an edge.
#if AA_SENSITIVITY == 1
    #define AA_EDGE_MIN 0.0833
    #define AA_EDGE_RELATIVE 0.25
#elif AA_SENSITIVITY == 2
    #define AA_EDGE_MIN 0.0625
    #define AA_EDGE_RELATIVE 0.166
#else
    #define AA_EDGE_MIN 0.0312
    #define AA_EDGE_RELATIVE 0.1
#endif
