/*
    Pumice - shadow map

    Draws the world as the sun or moon sees it. The colour target holds the tint of see-through
    blocks, which colours the light that passes through them.

    Plants and leaves that wave cast the shadow they would have at rest, so shadows on the ground hold still.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/shadow.glsl"

#ifdef VSH

out vec2 texCoord;
out vec4 glColor;
flat out float blockId;

attribute vec4 mc_Entity;

void main() {
    texCoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    glColor = gl_Color;
    blockId = mc_Entity.x;

    vec4 position = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * position;
    gl_Position.xyz = distortShadow(gl_Position.xyz);
}

#endif

#ifdef FSH

in vec2 texCoord;
in vec4 glColor;
flat in float blockId;

uniform sampler2D gtexture;
uniform int renderStage;

void main() {
    // Solid blocks let nothing through, and where nothing gets through no tint is asked for: depth is all they
    // leave. A loader that knows the stage beforehand has no texture to read and nothing to discard here.
    if (renderStage == MC_RENDER_STAGE_TERRAIN_SOLID) {
        gl_FragData[0] = vec4(1.0);
        return;
    }

    vec4 color = texture2D(gtexture, texCoord) * glColor;
    if (color.a < 0.1) discard;

    // Water lets most light through; other see-through blocks colour it by how solid they look.
    bool water = abs(blockId - float(ID_WATER)) < 0.5;
    float strength = water ? 0.35 : color.a;
    vec3 tint = mix(vec3(1.0), color.rgb, strength) * (1.0 - 0.35 * strength);
    gl_FragData[0] = vec4(tint, 1.0);
}

#endif
