#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next collapsing reactor accretion ring (docs/next/explosion.md "Stellar collapse"): a flat ring of plasma in
// the stabilizer plane, spiralling into the core. Inner parts orbit faster (the shear draws the gas into spiral arms) and
// the gas drifts inward; it is hottest and whitest at its inner edge, just outside the core's rim.
// texCoord0 = position in the plane in core radii (the ring spans 1.12 to 3.4). params.x = clock in seconds (wrapped at
// 1000 s; a collapse lasts twenty). params.y = collapse 0..1. params.z = intensity. Additive, two-sided.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

const float INNER = 1.12;
const float OUTER = 3.4;

void main() {
    vec2 p = texCoord0;
    float r = length(p);
    float t = params.x;
    float c = clamp(params.y, 0.0, 1.0);
    if (r < INNER * 0.96 || r > OUTER || c <= 0.0) discard;

    float around = atan(p.y, p.x) / DE_TAU + 0.5;
    float spin = t * 0.45 / pow(r, 1.5);
    vec3 q = vec3((around + spin) * 24.0, log(r) * 5.0 + t * 0.8, t * 0.25);
    float gas = 0.5 + 0.5 * deFbm(q, vec3(24.0, 64.0, 64.0), 3);
    float lanes = deRidge(q * vec3(1.0, 1.6, 1.0) + vec3(0.0, 7.0, 3.0), vec3(24.0, 64.0, 64.0), 2);

    float shape = smoothstep(INNER * 0.96, INNER * 1.12, r) * (1.0 - smoothstep(OUTER * 0.5, OUTER, r));
    float heat = exp(-(r - INNER) * 1.3);
    float body = shape * (0.2 + 1.2 * gas * gas + 0.5 * lanes) * (0.35 + 0.9 * heat);

    vec3 cool = vec3(1.0, 0.42, 0.18);
    vec3 hot = mix(vec3(1.0, 0.8, 0.55), vec3(0.7, 0.84, 1.0), smoothstep(0.4, 0.75, c));
    vec3 colour = mix(cool, hot, heat);
    colour = mix(colour, vec3(1.0), exp(-pow((r - INNER) / 0.1, 2.0)) * 0.7);
    vec3 glow = colour * body * smoothstep(0.0, 0.25, c) * (0.5 + 0.5 * c) * clamp(params.z, 0.0, 1.0);
    deOutput(deFogFade(vec4(glow, 1.0)));
}
