#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next detonation fireball (docs/next/visuals.md): an incandescent ball whose surface churns upward and cools
// to smoke as the blast ages. Drawn on a flattened sphere: texCoord0.x around (seamless at 0/1), texCoord0.y from the
// top pole (0) to the bottom pole (1). params.x = time in units of 10 ticks, seamless on a 100 unit wrap.
// params.y = cooling (0 while fresh, rising to 2 as it burns out). params.z = alpha.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

void main() {
    float time = params.x;
    float cooling = clamp(params.y * 0.5, 0.0, 1.0);
    float fade = clamp(params.z, 0.0, 1.0);
    vec2 uv = texCoord0;

    // Rising churn: noise y scrolls up 0.6 per unit (60 per wrap, period 6); z drifts 0.3 (30 per wrap, period 10).
    vec3 p = vec3(uv.x * 10.0, uv.y * 6.0 + time * 0.6, time * 0.3);
    vec3 period = vec3(10.0, 6.0, 10.0);
    vec2 warp = vec2(deFbm(p + vec3(0.0, 0.0, 3.5), period, 3), deFbm(p + vec3(0.0, 0.0, 7.5), period, 3));
    float churn = 0.5 + 0.5 * deFbm(p + vec3(warp * 0.8, 0.0), period, 5);

    // Hotter low down where the fireball is fed, cooler on top.
    float lift = 0.15 * (uv.y - 0.5);
    float heat = clamp(0.25 + 0.85 * churn + lift - 0.75 * cooling, 0.0, 1.0);

    vec3 colour = mix(vec3(0.08, 0.06, 0.05), vec3(0.8, 0.14, 0.03), smoothstep(0.05, 0.3, heat));
    colour = mix(colour, vec3(1.0, 0.58, 0.12), smoothstep(0.3, 0.6, heat));
    colour = mix(colour, vec3(1.0, 0.97, 0.85), smoothstep(0.6, 0.9, heat));
    float alpha = clamp(0.35 + 0.9 * churn - 0.3 * cooling, 0.0, 1.0) * fade;
    if (alpha <= 0.004) {
        discard;
    }
    deOutput(deFogBlend(vec4(colour, alpha)));
}
