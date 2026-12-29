/*
    Pumice - coloured light

    The game tells a pack how much block light reaches a spot, not what colour it has. So the
    lights are looked for, and remembered in a grid of one cell a block around the player.

    LIGHT_GATHER  a picture an eighth the size, in a corner of colortex4, of the light blocks in view:
                  how far away they are and, where they glow, their plain colour; the common warm
                  lights have one fixed colour
    LIGHT_GRID    for every cell of the grid in colortex5: is a light to be seen in this block now?
                  If so the cell takes its colour. A cell that holds a light keeps it while the
                  block is out of sight, and loses it once the block is seen without one. A cell
                  whose block has been seen through is air, and takes the colour of its neighbours,
                  a little weaker: colour spreads from the lights a block a frame, through the
                  space the player has looked into and not through rock.

    The geometry programs of the next frame read the colour for their spot from the grid. A light
    has to have been seen once; from then on it colours its surroundings from out of view as well.

    The grid is GRID_SIZE cells, laid out in colortex5 as GRID_SIZE.y tiles of GRID_SIZE.x by
    GRID_SIZE.z, eight to a row. It moves with the player in whole blocks.
*/

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex4;
uniform sampler2D colortex5;
uniform sampler2D depthtex0;
uniform mat4 gbufferModelView;
uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform vec3 cameraPositionFract;
uniform ivec3 cameraPositionInt;
uniform ivec3 previousCameraPositionInt;
uniform int frameCounter;
uniform float viewWidth;
uniform float viewHeight;

float distanceAt(ivec2 at, vec2 size) {
    vec2 uv = (vec2(at) + 0.5) / size;
    vec4 p = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, texelFetch(depthtex0, at, 0).r * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

// How much a colour, with its brightest channel at one, says about the light it is seen on.
float colourfulness(vec3 c) {
    return 1.05 - min(c.r, min(c.g, c.b));
}

#ifdef LIGHT_GRID
vec4 cellAt(ivec3 cell) {
    if (any(lessThan(cell, ivec3(0))) || any(greaterThanEqual(cell, GRID_SIZE))) return vec4(0.0);
    return texelFetch(colortex5, ivec2(cell.x + (cell.y % 8) * GRID_SIZE.x, cell.z + (cell.y / 8) * GRID_SIZE.z), 0);
}

// Where in a block the bright part of a light block may be: the middle, a standing or hanging
// lantern, the flame of a torch standing or on any of four walls, and the six faces of a whole block.
// The faces also tell rock from air.
const vec3 SPOTS[14] = vec3[14](
    vec3(0.5, 0.5, 0.5), vec3(0.5, 0.22, 0.5), vec3(0.5, 0.78, 0.5), vec3(0.5, 0.58, 0.5),
    vec3(0.2, 0.68, 0.5), vec3(0.8, 0.68, 0.5), vec3(0.5, 0.68, 0.2), vec3(0.5, 0.68, 0.8),
    vec3(-0.02, 0.5, 0.5), vec3(1.02, 0.5, 0.5), vec3(0.5, -0.02, 0.5), vec3(0.5, 1.02, 0.5),
    vec3(0.5, 0.5, -0.02), vec3(0.5, 0.5, 1.02));
#endif

void main() {
    vec2 size = vec2(viewWidth, viewHeight);
    vec4 result = vec4(0.0);

#ifdef LIGHT_GATHER
    vec2 tile = floor(size * LIGHT_TILE);
    if (gl_FragCoord.x < tile.x && gl_FragCoord.y < tile.y) {
        // Every other pixel of the eight by eight behind this one, each looked at by itself, since a
        // material does not blend: nothing two pixels wide and high is missed.
        ivec2 base = ivec2(gl_FragCoord.xy) * 8;
        float lamps = 0.0;
        float glowing = 0.0;
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                ivec2 at = base + ivec2(x, y) * 2;
                float material = texelFetch(colortex1, at, 0).b;
                bool lava = abs(material - MAT_LAVA) < 0.05;
                if ((material > MAT_LAMP - 0.05 && material < MAT_WARM + 0.05) || lava) {
                    // Any part of a light block says where a light is; only what glows says what colour.
                    result.a += distanceAt(at, size);
                    lamps += 1.0;
                    if (material > MAT_LIGHT - 0.05) {
                        // The hottest texels of a torch are white and say little about the colour of its light,
                        // and which texels are seen changes with every step. So a torch, a lantern or a fire is
                        // not asked, and in any other light a coloured texel counts for more than a pale one.
                        vec3 seen = material > MAT_WARM - 0.05 ? WARM_LIGHT : texelFetch(colortex0, at, 0).rgb;
                        seen /= max(max(seen.r, max(seen.g, seen.b)), 1.0e-4);
                        float says = colourfulness(seen);
                        result.rgb += seen * says;
                        glowing += says;
                    }
                }
            }
        }
        if (lamps > 0.0) result.a /= lamps;
        if (glowing > 0.0) result.rgb /= glowing;
    }
#else
    ivec2 at = ivec2(gl_FragCoord.xy);
    ivec2 tile = at / ivec2(GRID_SIZE.xz);
    ivec3 cell = ivec3(at.x % GRID_SIZE.x, tile.x + tile.y * 8, at.y % GRID_SIZE.z);
    if (cell.y < GRID_SIZE.y && tile.x < 8) {
        // The grid has moved on with the player; what was known of this block is where it was.
        ivec3 moved = cameraPositionInt - previousCameraPositionInt;
        vec4 before = cellAt(cell + moved);

        // The block of this cell, from the camera.
        vec3 corner = vec3(cell - GRID_SIZE / 2) - cameraPositionFract;
        ivec2 last = ivec2(floor(size * LIGHT_TILE)) - 1;
        vec3 found = vec3(0.0);
        float hits = 0.0;
        float colours = 0.0;

        // The middle of the block: is it in view, or close to it? Only then is there anything to
        // learn about the cell, and only every fourth frame is it looked at: a quarter of the
        // cells in each frame.
        vec3 middle = (gbufferModelView * vec4(corner + 0.5, 1.0)).xyz;
        vec4 middleClip = gbufferProjection * vec4(middle, 1.0);
        vec2 middleScreen = middleClip.xy / max(middleClip.w, 1.0e-4) * 0.5 + 0.5;
        float reach = 0.9 / max(middleClip.w, 0.5);
        bool looked = middleClip.w > -1.0 && all(greaterThan(middleScreen, vec2(-reach))) && all(lessThan(middleScreen, vec2(1.0 + reach)))
            && ((cell.x + cell.y * 2 + cell.z + frameCounter) & 3) == 0;
        // What is seen where the middle of the block lies: nearer than that by more than the block
        // is across, and the block is hidden; there is nothing to learn about it now.
        float behind = 0.0;
        bool middleSeen = looked && middleClip.w > 0.0 && all(greaterThan(middleScreen, vec2(0.02))) && all(lessThan(middleScreen, vec2(0.98)));
        if (middleSeen) {
            behind = distanceAt(ivec2(middleScreen * size), size) - length(middle);
            if (behind < -1.8) looked = false;
        }

        bool rock = false;
        for (int i = 0; i < 14 && looked; i++) {
            vec3 view = (gbufferModelView * vec4(corner + SPOTS[i], 1.0)).xyz;
            vec4 clip = gbufferProjection * vec4(view, 1.0);
            if (clip.w <= 0.0) continue;
            vec2 screen = clip.xy / clip.w * 0.5 + 0.5;
            if (any(lessThan(screen, vec2(0.0))) || any(greaterThan(screen, vec2(1.0)))) continue;
            // A face of the block that is turned this way and is what is seen there: the block is rock.
            if (i >= 8 && dot(SPOTS[i] - 0.5, corner + SPOTS[i]) < 0.0
                && abs(distanceAt(min(ivec2(screen * size), ivec2(size) - 1), size) - length(view)) < 0.08) rock = true;
            vec4 seen = texelFetch(colortex4, min(ivec2(screen * size * LIGHT_TILE), last), 0);
            if (seen.a > 0.0 && abs(seen.a - length(view)) < 0.35) {
                hits += 1.0;
                // Where the spot lies on a part that does not glow, the glow is looked for close by.
                ivec2 centre = min(ivec2(screen * size * LIGHT_TILE), last);
                for (int n = 0; n < 9 && seen.r + seen.g + seen.b <= 0.0; n++) {
                    vec4 near = texelFetch(colortex4, clamp(centre + ivec2(n % 3 - 1, n / 3 - 1) * 2, ivec2(0), last), 0);
                    if (near.a > 0.0 && abs(near.a - length(view)) < 0.35) seen.rgb = near.rgb;
                }
                if (seen.r + seen.g + seen.b > 0.0) {
                    float says = colourfulness(seen.rgb);
                    found += seen.rgb * says;
                    colours += says;
                }
            }
        }

        // What is known of the cell: alpha 1 down to 0.5 is a light, surely or less so; 0.25 is air
        // that has been seen through; 0 is rock, or not known.
        float kept = max(before.a * 2.0 - 1.0, 0.0);
        bool air = before.a > 0.1;

        if (looked && middleSeen) {
            if (behind > 0.3) air = true;
            // Seen, and no light in it: after a few looks like that a light is forgotten.
            if (behind > -0.9 && hits == 0.0) kept -= 0.34;
        }

        if (rock) air = false;

        if (colours > 0.0) {
            found /= max(max(found.r, max(found.g, found.b)), 1.0e-4);
            // The next look sees other texels, so a light known already comes to a new colour bit by bit.
            result = vec4(kept > 0.0 ? mix(before.rgb, found, 0.2 * colourfulness(found)) : found, 1.0);
        } else if (hits > 0.0 && kept > 0.0) {
            // The light is there, with its glowing part hidden from here: it keeps the colour it had.
            result = vec4(before.rgb, 1.0);
        } else if (kept > 0.0) {
            result = vec4(before.rgb, 0.5 + 0.5 * kept);
        } else if (air) {
            // Colour comes in from the cells around, and only through air: rock has none to give.
            vec3 east = cellAt(cell + moved + ivec3(1, 0, 0)).rgb, west = cellAt(cell + moved - ivec3(1, 0, 0)).rgb;
            vec3 up = cellAt(cell + moved + ivec3(0, 1, 0)).rgb, down = cellAt(cell + moved - ivec3(0, 1, 0)).rgb;
            vec3 south = cellAt(cell + moved + ivec3(0, 0, 1)).rgb, north = cellAt(cell + moved - ivec3(0, 0, 1)).rgb;
            vec3 strongest = max(max(east, west), max(max(up, down), max(south, north)));
            // Mostly the strongest neighbour, so colour travels far; partly all of them, so that two
            // colours meet without an edge.
            float giving = dot(vec3(1.0), step(1.0e-4, vec3(east.r + east.g + east.b, west.r + west.g + west.b, up.r + up.g + up.b)))
                         + dot(vec3(1.0), step(1.0e-4, vec3(down.r + down.g + down.b, south.r + south.g + south.b, north.r + north.g + north.b)));
            vec3 mean = (east + west + up + down + south + north) / max(giving, 1.0);
            result = vec4(mix(strongest, mean, 0.5) * GRID_FADE, 0.25);
        }
    }
#endif

    gl_FragData[0] = result;
}
