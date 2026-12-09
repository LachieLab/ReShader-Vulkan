/*
    Pumice - final

    Smooths jagged edges (FXAA) on the way to the screen.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

in vec2 texCoord;

uniform sampler2D colortex0;
uniform float viewWidth;
uniform float viewHeight;

void main() {
    vec3 color = texture2D(colortex0, texCoord).rgb;

#ifdef FXAA
    vec2 pixel = 1.0 / vec2(viewWidth, viewHeight);
    float lumaNW = luma(texture2D(colortex0, texCoord + pixel * vec2(-1.0, -1.0)).rgb);
    float lumaNE = luma(texture2D(colortex0, texCoord + pixel * vec2( 1.0, -1.0)).rgb);
    float lumaSW = luma(texture2D(colortex0, texCoord + pixel * vec2(-1.0,  1.0)).rgb);
    float lumaSE = luma(texture2D(colortex0, texCoord + pixel * vec2( 1.0,  1.0)).rgb);
    float lumaM = luma(color);
    float lumaMin = min(lumaM, min(min(lumaNW, lumaNE), min(lumaSW, lumaSE)));
    float lumaMax = max(lumaM, max(max(lumaNW, lumaNE), max(lumaSW, lumaSE)));

    // Only edges with enough contrast are touched.
    if (lumaMax - lumaMin > max(0.03, lumaMax * 0.125)) {
        vec2 direction = vec2(-((lumaNW + lumaNE) - (lumaSW + lumaSE)), (lumaNW + lumaSW) - (lumaNE + lumaSE));
        float reduce = max((lumaNW + lumaNE + lumaSW + lumaSE) * 0.03125, 1.0 / 128.0);
        direction = clamp(direction / (min(abs(direction.x), abs(direction.y)) + reduce), vec2(-8.0), vec2(8.0)) * pixel;

        // Blend along the edge: first a short stretch, then a longer one if it stays on the edge.
        vec3 near = 0.5 * (texture2D(colortex0, texCoord + direction * (1.0 / 3.0 - 0.5)).rgb
                         + texture2D(colortex0, texCoord + direction * (2.0 / 3.0 - 0.5)).rgb);
        vec3 wide = near * 0.5 + 0.25 * (texture2D(colortex0, texCoord - direction * 0.5).rgb
                                       + texture2D(colortex0, texCoord + direction * 0.5).rgb);
        float lumaWide = luma(wide);
        color = (lumaWide < lumaMin || lumaWide > lumaMax) ? near : wide;
    }
#endif

    gl_FragColor = vec4(color, 1.0);
}
