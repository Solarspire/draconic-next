#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next energy crystal (docs/next/visuals.md): luminous veins flowing through a faceted body.
// params.x = time in units of 50 ticks, seamless on a 300 unit wrap. params.y = distance fade (0 near, 1 far: settle to
// the palette's mid colour). params.z = tier: 0 basic, 1 wyvern, 2 draconic, 3 chaotic. viewPosition adds parallax.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;

#include <draconicnext:de_output.glsl>

// Per tier: deep body, glowing mid tone, hot vein colour.
const vec3 DEEP[4] = vec3[](vec3(0.01, 0.07, 0.12), vec3(0.08, 0.01, 0.16), vec3(0.18, 0.03, 0.0), vec3(0.03, 0.0, 0.01));
const vec3 MID[4] = vec3[](vec3(0.05, 0.45, 0.62), vec3(0.45, 0.12, 0.78), vec3(0.95, 0.38, 0.05), vec3(0.32, 0.01, 0.05));
const vec3 HOT[4] = vec3[](vec3(0.7, 1.0, 1.0), vec3(1.0, 0.72, 1.0), vec3(1.0, 0.92, 0.55), vec3(1.0, 0.16, 0.12));

void main() {
    float time = params.x;
    float fade = clamp(params.y, 0.0, 1.0);
    int tier = clamp(int(params.z + 0.5), 0, 3);

    vec2 parallax = viewPosition.xy * 0.06;
    // Noise time axis: drift 0.2 per unit, period 12 (60 per 300 unit wrap).
    vec3 p = vec3(texCoord0 * vec2(3.0, 6.0) + parallax, time * 0.2);
    vec3 period = vec3(64.0, 64.0, 12.0);

    float warp = deFbm(p * vec3(0.7, 0.7, 1.0), period, 2);
    float veins = pow(deRidge(p + vec3(warp * 0.8, -warp * 0.5, 0.0), period, 4), 4.0);
    vec2 cells = deCells(texCoord0 * 7.0 + parallax * 0.5, vec2(7.0), time / 25.0);
    float facets = 1.0 - smoothstep(0.0, 0.12, cells.y - cells.x);
    float breath = 0.5 + 0.5 * sin(DE_TAU * time / 6.0);

    float energy = 0.24 + 0.8 * veins + 0.1 * facets + 0.08 * breath + 0.12 * warp;
    vec3 colour = deRamp3(energy, DEEP[tier], MID[tier], HOT[tier]);
    colour = mix(colour, MID[tier] * 1.1, fade);
    deOutput(deFogBlend(vec4(colour, 1.0)));
}
