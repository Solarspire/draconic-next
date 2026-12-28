#ifndef DRACONICNEXT_DE_NOISE_GLSL
#define DRACONICNEXT_DE_NOISE_GLSL

// Draconic Next shader noise (docs/next/visuals.md, section 3). Every field here tiles exactly on a whole-number period
// per axis, so the effects can loop their clocks on the wrap periods the Java callers use (DEShaders.wrap).

const float DE_TAU = 6.28318530718;

// 32 bit avalanche: multiply/xor-shift rounds so neighbouring cells get unrelated values.
uint deMix(uint h) {
    h ^= h >> 16u;
    h *= 0x21F0AAADu;
    h ^= h >> 15u;
    h *= 0x735A2D97u;
    h ^= h >> 15u;
    return h;
}

// Wraps an integer-valued lattice cell onto [0, period). The half-cell bias keeps floor() away from exact integers.
vec3 deWrap(vec3 cell, vec3 period) {
    return cell - period * floor((cell + 0.5) / period);
}

vec2 deWrap(vec2 cell, vec2 period) {
    return cell - period * floor((cell + 0.5) / period);
}

// Hash of a wrapped (non-negative, integer-valued) cell to [0, 1); salt selects an independent stream.
float deHash(vec3 cell, uint salt) {
    uvec3 c = uvec3(cell + 0.5);
    uint h = deMix(c.x * 0x8DA6B343u ^ salt);
    h = deMix(h ^ (c.y * 0xD8163841u));
    h = deMix(h ^ (c.z * 0xCB1AB31Fu));
    return float(h >> 8u) * (1.0 / 16777216.0);
}

float deHash(vec2 cell, uint salt) {
    return deHash(vec3(cell, 0.0), salt);
}

// Pseudo-random unit vector for a lattice corner (uniform on the sphere).
vec3 deGradient(vec3 cell) {
    float angle = deHash(cell, 0x9E3779B9u) * DE_TAU;
    float z = deHash(cell, 0x632BE5ABu) * 2.0 - 1.0;
    float r = sqrt(max(0.0, 1.0 - z * z));
    return vec3(r * cos(angle), r * sin(angle), z);
}

float deCorner(vec3 cell, vec3 offset, vec3 f, vec3 period) {
    return dot(deGradient(deWrap(cell + offset, period)), f - offset);
}

// Tiling gradient noise, about [-1, 1].
float deNoise(vec3 p, vec3 period) {
    vec3 i = floor(p);
    vec3 f = p - i;
    vec3 w = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float x00 = mix(deCorner(i, vec3(0.0, 0.0, 0.0), f, period), deCorner(i, vec3(1.0, 0.0, 0.0), f, period), w.x);
    float x10 = mix(deCorner(i, vec3(0.0, 1.0, 0.0), f, period), deCorner(i, vec3(1.0, 1.0, 0.0), f, period), w.x);
    float x01 = mix(deCorner(i, vec3(0.0, 0.0, 1.0), f, period), deCorner(i, vec3(1.0, 0.0, 1.0), f, period), w.x);
    float x11 = mix(deCorner(i, vec3(0.0, 1.0, 1.0), f, period), deCorner(i, vec3(1.0, 1.0, 1.0), f, period), w.x);
    return 1.4 * mix(mix(x00, x10, w.y), mix(x01, x11, w.y), w.z);
}

// Fractal sum: each octave doubles frequency and period and halves amplitude. Scaled to about [-1, 1]
// (standard deviation about 0.25).
float deFbm(vec3 p, vec3 period, int octaves) {
    float sum = 0.0;
    float amplitude = 1.0;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += amplitude * deNoise(p, period);
        total += amplitude;
        p = p * 2.0 + vec3(3.17, 11.83, 5.41);
        period *= 2.0;
        amplitude *= 0.5;
    }
    return 1.6 * sum / total;
}

// Ridged fractal sum in [0, 1]: thin bright creases where the noise crosses zero.
float deRidge(vec3 p, vec3 period, int octaves) {
    float sum = 0.0;
    float amplitude = 1.0;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = 1.0 - abs(deNoise(p, period));
        sum += amplitude * n * n;
        total += amplitude;
        p = p * 2.0 + vec3(7.29, 2.61, 13.07);
        period *= 2.0;
        amplitude *= 0.55;
    }
    return sum / total;
}

// Tiling cellular noise: one feature point per cell, each circling its cell centre once per unit of phase.
// Returns the nearest and second nearest feature distances.
vec2 deCells(vec2 p, vec2 period, float phase) {
    vec2 i = floor(p);
    vec2 f = p - i;
    float d1 = 9.0;
    float d2 = 9.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 offset = vec2(float(x), float(y));
            vec2 cell = deWrap(i + offset, period);
            float spin = DE_TAU * (phase + deHash(cell, 0x1B873593u));
            float reach = 0.18 + 0.2 * deHash(cell, 0xE6546B64u);
            vec2 point = offset + 0.5 + reach * vec2(cos(spin), sin(spin)) - f;
            float d = dot(point, point);
            if (d < d1) {
                d2 = d1;
                d1 = d;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    return sqrt(vec2(d1, d2));
}

// Three-stop gradient: a at 0, b at 0.5, c at 1.
vec3 deRamp3(float t, vec3 a, vec3 b, vec3 c) {
    t = clamp(t, 0.0, 1.0);
    return t < 0.5 ? mix(a, b, t * 2.0) : mix(b, c, t * 2.0 - 1.0);
}

// ---------------------------------------------------------------------------------------------------------------------
// Fast lattice noise (docs/next/visuals.md, section 3). Two multiply-add-xorshift rounds hash a whole lattice corner at
// once, and the gradients come from a fixed set of edge directions, so these cost a fraction of deNoise per sample. The
// 3D variant feeds the reactor beams, the 4D variant (three space axes plus a looping time axis) the reactor core.

// Four interleaved multiply-add-xorshift lanes: every output word depends on all four inputs.
uvec4 deMix4(uvec4 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.w; v.y += v.z * v.x; v.z += v.x * v.y; v.w += v.y * v.z;
    v ^= v >> 16u;
    v.x += v.y * v.w; v.y += v.z * v.x; v.z += v.x * v.y; v.w += v.y * v.z;
    return v;
}

// One of the 12 cube edge directions.
vec3 deEdge3(uint h) {
    uint k = h % 12u;
    float a = (k & 1u) != 0u ? -1.0 : 1.0;
    float b = (k & 2u) != 0u ? -1.0 : 1.0;
    uint axis = k >> 2u;
    return axis == 0u ? vec3(0.0, a, b) : (axis == 1u ? vec3(a, 0.0, b) : vec3(a, b, 0.0));
}

// One of the 32 tesseract edge directions.
vec4 deEdge4(uint h) {
    float a = (h & 1u) != 0u ? -1.0 : 1.0;
    float b = (h & 2u) != 0u ? -1.0 : 1.0;
    float c = (h & 4u) != 0u ? -1.0 : 1.0;
    uint axis = (h >> 3u) & 3u;
    return axis == 0u ? vec4(0.0, a, b, c) : (axis == 1u ? vec4(a, 0.0, b, c) : (axis == 2u ? vec4(a, b, 0.0, c) : vec4(a, b, c, 0.0)));
}

float deFastCorner(vec3 cell, vec3 offset, vec3 f, vec3 period, uint salt) {
    uvec3 c = uvec3(deWrap(cell + offset, period) + 0.5);
    return dot(deEdge3(deMix4(uvec4(c, salt)).x), f - offset);
}

// Tiling gradient noise like deNoise, about [-1, 1]; salt picks an independent field.
float deFastNoise(vec3 p, vec3 period, uint salt) {
    vec3 i = floor(p);
    vec3 f = p - i;
    vec3 w = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float x00 = mix(deFastCorner(i, vec3(0.0, 0.0, 0.0), f, period, salt), deFastCorner(i, vec3(1.0, 0.0, 0.0), f, period, salt), w.x);
    float x10 = mix(deFastCorner(i, vec3(0.0, 1.0, 0.0), f, period, salt), deFastCorner(i, vec3(1.0, 1.0, 0.0), f, period, salt), w.x);
    float x01 = mix(deFastCorner(i, vec3(0.0, 0.0, 1.0), f, period, salt), deFastCorner(i, vec3(1.0, 0.0, 1.0), f, period, salt), w.x);
    float x11 = mix(deFastCorner(i, vec3(0.0, 1.0, 1.0), f, period, salt), deFastCorner(i, vec3(1.0, 1.0, 1.0), f, period, salt), w.x);
    return 0.95 * mix(mix(x00, x10, w.y), mix(x01, x11, w.y), w.z);
}

// Fractal sum of deFastNoise, about [-1, 1] (standard deviation about 0.25). Octaves double frequency and period.
float deFastFbm(vec3 p, vec3 period, int octaves, uint salt) {
    float sum = 0.0;
    float amplitude = 1.0;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += amplitude * deFastNoise(p, period, salt + uint(i) * 0x9E37u);
        total += amplitude;
        p = p * 2.0 + vec3(1.37, 4.71, 2.93);
        period *= 2.0;
        amplitude *= 0.5;
    }
    return 1.6 * sum / total;
}

vec4 deWrap4(vec4 cell, vec4 period) {
    return cell - period * floor((cell + 0.5) / period);
}

float deCorner4(vec4 cell, vec4 offset, vec4 f, vec4 period, uint salt) {
    uvec4 c = uvec4(deWrap4(cell + offset, period) + 0.5);
    c.w ^= salt;
    return dot(deEdge4(deMix4(c).x), f - offset);
}

// Tiling 4D gradient noise, about [-1, 1]. The sixteen corners are folded one axis at a time.
float deNoise4(vec4 p, vec4 period, uint salt) {
    vec4 i = floor(p);
    vec4 f = p - i;
    vec4 w = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float layer[2];
    for (int l = 0; l < 2; l++) {
        float lw = float(l);
        float x00 = mix(deCorner4(i, vec4(0.0, 0.0, 0.0, lw), f, period, salt), deCorner4(i, vec4(1.0, 0.0, 0.0, lw), f, period, salt), w.x);
        float x10 = mix(deCorner4(i, vec4(0.0, 1.0, 0.0, lw), f, period, salt), deCorner4(i, vec4(1.0, 1.0, 0.0, lw), f, period, salt), w.x);
        float x01 = mix(deCorner4(i, vec4(0.0, 0.0, 1.0, lw), f, period, salt), deCorner4(i, vec4(1.0, 0.0, 1.0, lw), f, period, salt), w.x);
        float x11 = mix(deCorner4(i, vec4(0.0, 1.0, 1.0, lw), f, period, salt), deCorner4(i, vec4(1.0, 1.0, 1.0, lw), f, period, salt), w.x);
        layer[l] = mix(mix(x00, x10, w.y), mix(x01, x11, w.y), w.z);
    }
    return 0.85 * mix(layer[0], layer[1], w.w);
}

// Fractal sum of deNoise4, about [-1, 1] (standard deviation about 0.25).
float deFbm4(vec4 p, vec4 period, int octaves, uint salt) {
    float sum = 0.0;
    float amplitude = 1.0;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += amplitude * deNoise4(p, period, salt + uint(i) * 0x9E37u);
        total += amplitude;
        p = p * 2.0 + vec4(1.37, 4.71, 2.93, 3.61);
        period *= 2.0;
        amplitude *= 0.5;
    }
    return 1.6 * sum / total;
}

#endif
