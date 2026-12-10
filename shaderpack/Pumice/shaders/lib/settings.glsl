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

const int   shadowMapResolution     = 1536;  // [1024 1536 2048 3072 4096]
const float shadowDistance          = 128.0; // [64.0 96.0 128.0 160.0 192.0 256.0]
const float sunPathRotation         = -30.0; // [-40.0 -30.0 -20.0 -10.0 0.0 10.0 20.0 30.0 40.0]
const float shadowDistanceRenderMul = 1.0;
const float shadowIntervalSize      = 2.0;
const bool  shadowHardwareFiltering = false;

// ---------------------------------------------------------------- Lighting

#define HANDHELD_LIGHT
#define BLOCKLIGHT_WARMTH 1.0 // [0.0 0.5 1.0 1.5]
#define EMISSIVE_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define MIN_LIGHT 1.0 // [0.0 0.5 1.0 1.5 2.0 3.0]
//#define SSAO

const float ambientOcclusionLevel = 1.0; // [0.0 0.25 0.5 0.75 1.0]

// ---------------------------------------------------------------- Atmosphere

#define FOG
#define FOG_DENSITY 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define CHUNK_FADE
//#define VOLUMETRIC_LIGHT
#define VL_SAMPLES 8 // [6 8 12 16]

// ---------------------------------------------------------------- Water

#define WATER_WAVES
#define WATER_REFLECTIONS
//#define WATER_SSR
#define WATER_OPACITY 1.0 // [0.5 0.75 1.0 1.25 1.5]

// ---------------------------------------------------------------- Plants

#define WAVING_PLANTS
#define WAVING_LEAVES
#define WAVING_SPEED 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]

// ---------------------------------------------------------------- Image

#define BLOOM
#define BLOOM_STRENGTH 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define FXAA
#define FXAA_STEPS 6
#define FXAA_SPECKLE 0.5
#define SHARPENING 1 // [0 1 2 3 4]
#define EXPOSURE 1.0 // [0.7 0.8 0.9 1.0 1.1 1.2 1.3 1.5]
#define SATURATION 1.05 // [0.8 0.9 1.0 1.05 1.1 1.2 1.3]
#define CONTRAST 1.0 // [0.9 0.95 1.0 1.05 1.1 1.2]
#define VIGNETTE 0.25 // [0.0 0.15 0.25 0.35 0.5]

// ---------------------------------------------------------------- Buffers
/*
    colortex0  scene colour, linear and unclamped until the last composite program
    colortex1  rg: normal, b: material, a: sky light
    colortex2  bloom work area

const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA8;
const int colortex2Format = R11F_G11F_B10F;
const int shadowcolor0Format = RGBA8;

const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 1.0);
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const bool colortex2Clear = false;
const bool shadowcolor0Nearest = false;
const bool shadowtex0Nearest = true;
const bool shadowtex1Nearest = true;
*/

// Materials written to colortex1.b
#define MAT_NONE   0.0
#define MAT_SOLID  0.2
#define MAT_WATER  0.6
#define MAT_HAND   0.8

// Block ids from block.properties
#define ID_PLANT      10001
#define ID_TALL_PLANT 10002
#define ID_LEAVES     10003
#define ID_HANGING    10004
#define ID_WATER      10010
#define ID_LAVA       10011
#define ID_EMISSIVE   10020
#define ID_FIRE       10021
