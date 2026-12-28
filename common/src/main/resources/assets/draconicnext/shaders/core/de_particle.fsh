#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Shader particles (docs/next/visuals.md, section 10): every particle is a camera-facing quad whose shape is drawn here,
// no sprite. local = quad position in [-1, 1]; data = (clock s, seed, life 0..1, kind); heatGlow = (heat, glow).
// Kinds: 0 plasma ember, 1 plasma spark (streak along +x), 2 smoke. Output is premultiplied emission + coverage.
// Heat follows the reactor core palette: 0 blue-cyan, 0.5 violet-white, 1 orange-red.
layout(location = 0) in vec2 local;
layout(location = 1) in vec4 tint;
layout(location = 2) in vec4 data;
layout(location = 3) in vec2 heatGlow;
layout(location = 4) in vec3 lightColour;

#include <draconicnext:de_output.glsl>

const vec3 PERIOD = vec3(64.0);

// Four-stop ramp: shadow, body, glow, peak.
vec3 ramp(float v, vec3 shadow, vec3 body, vec3 glow, vec3 peak) {
    v = clamp(v, 0.0, 1.0);
    if (v < 0.4) return mix(shadow, body, v / 0.4);
    if (v < 0.75) return mix(body, glow, (v - 0.4) / 0.35);
    return mix(glow, peak, (v - 0.75) / 0.25);
}

vec3 plasma(float v, float heat) {
    vec3 blue = ramp(v, vec3(0.01, 0.03, 0.16), vec3(0.04, 0.22, 0.75), vec3(0.2, 0.66, 1.0), vec3(0.88, 0.97, 1.0));
    vec3 violet = ramp(v, vec3(0.1, 0.03, 0.24), vec3(0.45, 0.3, 0.95), vec3(0.8, 0.72, 1.0), vec3(1.0, 0.98, 1.0));
    vec3 red = ramp(v, vec3(0.22, 0.02, 0.0), vec3(0.88, 0.22, 0.03), vec3(1.0, 0.6, 0.15), vec3(1.0, 0.95, 0.78));
    return heat < 0.5 ? mix(blue, violet, heat * 2.0) : mix(violet, red, heat * 2.0 - 1.0);
}

// Seed-dependent offset into the noise field, so no two particles share a pattern.
vec3 seedOffset(float seed) {
    return vec3(mod(seed * 7.13, 64.0), mod(seed * 3.71 + 17.0, 64.0), mod(seed * 5.29 + 31.0, 64.0));
}

// Glowing plasma orb: a small storm-churned sphere with bright filaments, a soft halo and two slow flares.
vec4 ember(float r, float edge, float clock, float seed, float life, float heat) {
    const float R = 0.34;
    vec3 emission = vec3(0.0);
    float coverage = 0.0;
    float body = 1.0 - smoothstep(R - edge, R, r);
    if (body > 0.0) {
        vec2 d = local / R;
        float z = sqrt(max(0.0, 1.0 - dot(d, d)));
        // The surface turns slowly about the vertical axis.
        float spin = clock * 0.9 + seed;
        vec3 n = vec3(d.x * cos(spin) + z * sin(spin), d.y, -d.x * sin(spin) + z * cos(spin));
        vec3 p = n * 1.7 + seedOffset(seed) + vec3(0.0, clock * 0.5, 0.0);
        float storm = deFastFbm(p, PERIOD, 2, 11u);
        float fold = 1.0 - abs(deFastNoise(p * 1.9 + storm, PERIOD, 23u));
        float filaments = pow(fold, 8.0);
        float v = clamp(0.5 + 0.8 * storm + 0.5 * filaments, 0.0, 1.0) * (0.62 + 0.38 * z);
        emission = plasma(v, heat) * (1.1 + 1.4 * filaments) * body;
        coverage = 0.45 * body;
    }
    // Halo: bright just outside the limb, gone well inside the quad.
    float halo = exp(-max(r - R * 0.85, 0.0) * 6.5) * (1.0 - smoothstep(0.55, 1.0, r));
    float angle = atan(local.y, local.x);
    float flares = pow(max(0.0, cos(2.0 * angle + clock * 0.8 + seed * 1.7)), 24.0) * exp(-max(r - R, 0.0) * 4.0)
            * (1.0 - smoothstep(0.7, 1.0, r));
    emission += plasma(0.82, heat) * (halo * 0.75 + flares * 0.6) * (1.0 - body);
    coverage += 0.05 * halo * (1.0 - body);
    // Flicker, and a dimmer, cooler orb as it burns out.
    float flicker = 1.0 + 0.12 * sin(clock * 23.0 + seed * 4.1) * sin(clock * 7.0 + seed);
    emission *= flicker * (1.0 - 0.45 * smoothstep(0.6, 1.0, life));
    return vec4(emission, coverage);
}

// Spark: a thin streak along +x with a white-hot head, cooling as it flies.
vec4 spark(float clock, float seed, float life, float heat) {
    float along = local.x;
    float width = mix(0.05, 0.13, smoothstep(-1.0, 0.6, along));
    float across = local.y / width;
    float tail = smoothstep(-0.95, 0.1, along) * (1.0 - smoothstep(0.62, 0.8, along));
    float streak = exp(-across * across * 1.6) * tail;
    vec2 h = vec2(along - 0.55, local.y) / vec2(0.16, 0.12);
    float head = exp(-dot(h, h) * 1.2);
    float v = 1.0 - 0.55 * life;
    float flicker = 1.0 + 0.2 * sin(clock * 41.0 + seed * 3.3);
    vec3 emission = plasma(v, heat) * (streak * 1.4 + head * 2.4) * flicker;
    return vec4(emission, 0.2 * max(streak, head));
}

// Smoke: a soft billowing puff with a wobbling edge that thins and frays as it ages, self-shadowed from above, lit by
// the world and, while young, glowing faintly from inside with the heat it carries.
vec4 smoke(float r, float clock, float seed, float life, float heat, float glow) {
    vec3 p = vec3(local * 0.95, clock * 0.15) + seedOffset(seed);
    float n = deFastFbm(p, PERIOD, 3, 41u);
    // A wobbling, slowly shrinking outline that never reaches the quad edge, with lumpy billows inside.
    float outline = 1.0 - smoothstep(0.35, 0.95, r - 0.22 * n + 0.08 * life);
    outline *= 1.0 - smoothstep(0.8, 1.0, r);
    float density = outline * clamp(0.85 + 1.2 * n, 0.0, 1.3);
    // Ageing erodes the thin parts first, then everything thins out.
    density = clamp(density - life * (0.25 + 0.6 * clamp(0.4 - n, 0.0, 1.0)), 0.0, 1.0) * (1.0 - 0.35 * life);
    if (density <= 0.002) return vec4(0.0);
    // Light from above: where the puff thickens toward the light, this side lies in its shadow.
    float toward = deFastFbm(p + vec3(0.0, 0.2, 0.0), PERIOD, 2, 41u);
    float shade = clamp(0.75 - (toward - n) * 2.4 + local.y * 0.3, 0.25, 1.25);
    vec3 base = vec3(0.09, 0.083, 0.078) * tint.rgb;
    vec3 lit = base * shade * (0.2 + 0.8 * lightColour);
    float alpha = density * 0.88;
    float inner = glow * (1.0 - smoothstep(0.0, 0.45, life));
    vec3 emission = plasma(0.5 + 0.3 * n, heat) * inner * density * density * 0.7;
    return vec4(lit * alpha + emission, alpha);
}

void main() {
    float r = length(local);
    // Derivatives before any branching (pixel quads may straddle two particles).
    float edge = fwidth(r) * 1.5;
    if (r > 1.0) {
        discard;
    }
    float clock = data.x;
    float seed = data.y;
    float life = clamp(data.z, 0.0, 1.0);
    float kind = data.w;
    vec4 colour;
    if (kind < 0.5) {
        colour = ember(r, edge, clock, seed, life, heatGlow.x);
        colour.rgb *= tint.rgb;
    } else if (kind < 1.5) {
        colour = spark(clock, seed, life, heatGlow.x);
        colour.rgb *= tint.rgb;
    } else {
        colour = smoke(r, clock, seed, life, heatGlow.x, heatGlow.y);
    }
    colour *= tint.a;
    if (colour.a <= 0.0 && max(colour.r, max(colour.g, colour.b)) <= 0.0) {
        discard;
    }
    deOutput(deFogPremultiplied(colour));
}
