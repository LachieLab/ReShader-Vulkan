/* Pumice - helpers without uniforms */

const float PI = 3.14159265;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec3 toLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

// How much of what comes from a water surface is its mirror image, by how squarely it is looked at.
float waterFresnel(float facing) {
    return 0.03 + 0.97 * pow(1.0 - facing, 3.6);
}

// The game's water colours are a very strong blue. This takes them towards the blue-green of real water;
// colours that are not mostly blue, such as a swamp's, stay as they are.
vec3 waterHue(vec3 c) {
    return max(c, c.b * vec3(0.20, 0.62, 0.0));
}

float square(float x) {
    return x * x;
}

// Octahedral encoding of a unit vector into two [0, 1] values.
vec2 encodeNormal(vec3 n) {
    n /= abs(n.x) + abs(n.y) + abs(n.z);
    vec2 e = n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    return e * 0.5 + 0.5;
}

vec3 decodeNormal(vec2 e) {
    e = e * 2.0 - 1.0;
    vec3 n = vec3(e, 1.0 - abs(e.x) - abs(e.y));
    float t = max(-n.z, 0.0);
    n.x += n.x >= 0.0 ? -t : t;
    n.y += n.y >= 0.0 ? -t : t;
    return normalize(n);
}

// The same for water, in world space. Its surface nearly always looks almost straight up, and there the steps between
// the values have to be tiny, or the mirror image jumps about: they are finest around that direction, which has one exactly.
vec2 encodeWaterNormal(vec3 n) {
    vec2 e = encodeNormal(n.xzy) * 2.0 - 1.0;
    e = sqrt(abs(e)) * vec2(e.x < 0.0 ? -1.0 : 1.0, e.y < 0.0 ? -1.0 : 1.0);
    return (e * 127.0 + 128.0) / 255.0;
}

vec3 decodeWaterNormal(vec2 e) {
    e = clamp((e * 255.0 - 128.0) / 127.0, -1.0, 1.0);
    return decodeNormal(e * abs(e) * 0.5 + 0.5).xzy;
}

// Interleaved gradient noise: a well spread value per pixel.
// An even 4 by 4 pattern of sixteen steps from 0 to just under 1, for thinning a surface out pixel by pixel.
float orderedPattern(vec2 p) {
    vec2 a = floor(p);
    vec2 b = floor(p * 0.5);
    return fract(a.x * 0.5 + a.y * a.y * 0.75) * 0.25 + fract(b.x * 0.5 + b.y * b.y * 0.75);
}

float pixelNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

// A smooth random height, one bump to a unit.
float bumps(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = p - cell;
    f = f * f * (3.0 - 2.0 * f);
    vec4 corner = vec4(cell, cell + 1.0);
    vec4 h = fract(sin(mod(corner.xzxz * 127.1 + corner.yyww * 311.7, 6283.1853)) * 4375.85);
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y);
}
