#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next collapsing reactor corona (docs/next/explosion.md "Stellar collapse"): a camera-facing glow hugging the
// contracting core, a tight white-hot rim and coronal streamers that stream inward and reach further as the core tightens.
// texCoord0 = position on the square in core radii (the rim at 1, the square reaches 4). params.x = clock in seconds
// (wrapped at 1000 s; a collapse lasts twenty). params.y = collapse 0..1. params.z = intensity. Additive.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

void main() {
    vec2 p = texCoord0;
    float r = length(p);
    float t = params.x;
    float c = clamp(params.y, 0.0, 1.0);
    if (r > 4.0 || c <= 0.0) discard;

    // Streamers: noise around the rim (24 cells, seamless at the angle wrap), flowing inward along log r.
    float around = atan(p.y, p.x) / DE_TAU + 0.5;
    vec3 q = vec3(around * 24.0, log(max(r, 0.2)) * 3.0 + t * 0.9, t * 0.15);
    float streak = 0.5 + 0.5 * deFbm(q, vec3(24.0, 64.0, 64.0), 3);
    float reach = mix(3.2, 1.5, c);
    float halo = exp(-max(r - 1.0, 0.0) * reach);
    float rim = exp(-pow((r - 1.03) / 0.07, 2.0));
    float body = halo * (0.25 + 1.1 * streak * streak) + rim * 1.4;

    vec3 colour = mix(vec3(1.0, 0.5, 0.26), vec3(0.62, 0.78, 1.0), smoothstep(0.3, 0.75, c));
    colour = mix(colour, vec3(1.0), clamp(rim * 0.7 + smoothstep(0.88, 1.0, c) * 0.3, 0.0, 1.0));
    float edge = 1.0 - smoothstep(3.0, 4.0, r);
    vec3 glow = colour * body * edge * c * clamp(params.z, 0.0, 1.0);
    deOutput(deFogFade(vec4(glow, 1.0)));
}
