#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_fog.glsl>

// Draconic Next fusion flare: camera-facing glows of the crafting core and of the ingredient orbs.
// texCoord0 = quad coordinates (0..1), vertexColor.rgb = tier tint, vertexColor.a = mode (>= 0.5 core flare, < 0.5 orb
// glow). params.x = time in seconds (wrapped), params.y = intensity, params.z = burst (core: 0..1, extra rays on
// completion; orb: seed for its ray phase).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

void main() {
    vec2 p = texCoord0 * 2.0 - 1.0;
    float r = length(p);
    float time = params.x;
    float intensity = params.y;
    float burst = params.z;
    vec3 tint = vertexColor.rgb;
    float a = atan(p.y, p.x);
    float edge = 1.0 - smoothstep(0.8, 1.0, r);

    if (vertexColor.a < 0.5) {
        // Orb glow: a bright limb hugging the orb's silhouette (radius 0.36 of the quad), a soft halo outside it and
        // two slow rays; the inside stays clear so the ingredient carried in the orb remains visible.
        float limb = exp(-((r - 0.36) * 11.0) * ((r - 0.36) * 11.0));
        float outside = smoothstep(0.22, 0.4, r);
        float halo = exp(-r * r * 5.0) * 0.55 * outside;
        float rays = pow(abs(cos(a * 2.0 + time * 1.3 + burst)), 30.0) * (1.0 - smoothstep(0.3, 1.0, r)) * outside * 0.6;
        vec3 color = (mix(tint, vec3(1.0), limb * 0.55) * limb * 1.3 + tint * (halo + rays)) * intensity * edge;
        deOutput(deFogFade(vec4(color, 1.0)));
        return;
    }

    float heart = exp(-r * r * 20.0);
    float halo = exp(-r * r * 4.5) * 0.45;
    float ringRadius = 0.5 + 0.06 * sin(time * 2.7);
    float ring = exp(-((r - ringRadius) * 13.0) * ((r - ringRadius) * 13.0)) * (0.25 + 0.5 * burst);

    float rays = pow(abs(cos(a * 3.0 + time * 0.9)), 26.0) + 0.7 * pow(abs(cos(a * 4.0 - time * 1.4)), 34.0);
    rays *= (1.0 - smoothstep(0.05, 1.0, r)) * (0.3 + 1.6 * burst);

    vec3 color = (mix(tint, vec3(1.0), heart) * (heart * 1.7 + halo) + tint * (ring + rays)) * intensity * edge;
    deOutput(deFogFade(vec4(color, 1.0)));
}
