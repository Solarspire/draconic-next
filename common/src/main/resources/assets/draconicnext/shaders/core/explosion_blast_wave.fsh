#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next detonation blast ring (docs/next/visuals.md): a band of burning debris around the equator of a
// flattened sphere that cools to smoke as it spreads. texCoord0.x runs around (seamless at 0/1), texCoord0.y pole to
// pole. params.x = time in units of 10 ticks, seamless on a 100 unit wrap. params.y = scale (0..1 over the ring's
// life). params.z = alpha.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

void main() {
    float time = params.x;
    float scale = clamp(params.y, 0.0, 1.0);
    float fade = clamp(params.z, 0.0, 1.0);
    float around = texCoord0.x;
    float off = abs(texCoord0.y - 0.5);

    float halfWidth = 0.14 + 0.22 * scale;
    float band = 1.0 - smoothstep(halfWidth * 0.35, halfWidth, off);

    // Fire rolls away from the equator: noise y scrolls 0.5 per unit (50 per wrap, period 5); z drifts 0.2 (period 10).
    vec3 p = vec3(around * 16.0, off * 10.0 - time * 0.5, time * 0.2);
    float fire = 0.5 + 0.5 * deFbm(p, vec3(16.0, 5.0, 10.0), 5);
    float flames = pow(deRidge(p * vec3(2.0, 1.0, 1.0), vec3(32.0, 5.0, 10.0), 3), 3.0);

    float heat = band * (0.35 + 0.65 * fire + 0.35 * flames) * (1.0 - 0.6 * scale);
    float density = band * smoothstep(0.25, 0.65, fire + 0.2 * flames);

    vec3 smoke = vec3(0.09, 0.07, 0.06);
    vec3 colour = mix(smoke, vec3(0.75, 0.12, 0.02), smoothstep(0.1, 0.35, heat));
    colour = mix(colour, vec3(1.0, 0.55, 0.1), smoothstep(0.3, 0.55, heat));
    colour = mix(colour, vec3(1.0, 0.92, 0.6), smoothstep(0.55, 0.8, heat));
    float alpha = clamp(density * 1.3, 0.0, 1.0) * fade;
    if (alpha <= 0.004) {
        discard;
    }
    deOutput(deFogBlend(vec4(colour, alpha)));
}
