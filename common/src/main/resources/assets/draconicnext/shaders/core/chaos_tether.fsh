#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_fog.glsl>

// Draconic Next chaos tether: the energy link from a guardian crystal to the Chaos Guardian.
// Drawn on two nested tubes. texCoord0.x = angle around the tube (0..1), texCoord0.y = blocks from the crystal.
// vertexColor.g = view facing (0.5 + 0.5 * dot(normal, toCamera)), vertexColor.b = layer (0 inner core, 1 outer sheath).
// params.x = time in seconds (wrapped), params.y = tether length in blocks, params.z = intensity.
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    float angle = texCoord0.x;
    float along = texCoord0.y;
    float time = params.x;
    float len = max(params.y, 0.001);
    float intensity = params.z;

    float signedFacing = vertexColor.g * 2.0 - 1.0;
    float facing = abs(signedFacing);
    float edge = 1.0 - facing;
    // The far wall of each tube shows through dimmer, which reads as depth.
    float wall = signedFacing >= 0.0 ? 1.0 : 0.45;
    bool core = vertexColor.b < 0.5;

    float ends = smoothstep(0.0, 1.2, along) * smoothstep(0.0, 2.5, len - along);

    // Energy packets drain from the crystal into the guardian.
    float packets = pow(0.5 + 0.5 * sin((along * 0.45 - time * 5.0) * 6.28318530718), 5.0);

    vec3 crimson = vec3(1.0, 0.07, 0.1);
    vec3 violet = vec3(0.78, 0.12, 1.0);
    vec3 whiteHot = vec3(1.0, 0.86, 0.92);

    vec3 color;
    if (core) {
        // Hot filament: brightest where it faces the camera, flaring with each packet.
        color = whiteHot * (0.45 + 0.55 * facing) * (0.7 + 0.9 * packets);
    } else {
        // Plasma sheath: a glowing shell, brightest at its silhouette like a lit volume.
        float shell = 0.12 + 0.95 * pow(edge, 1.6);
        vec3 plasma = crimson * shell * (0.45 + 0.7 * packets);

        // Torn filaments streaming along the sheath.
        float filaments = smoothstep(0.6, 1.0, valueNoise(vec2(angle * 9.0, along * 1.1 - time * 9.0)));

        // Two counter-wound strands spiralling around the sheath.
        float twist = angle - along * 0.12 + time * 0.65;
        float s1 = fract(twist * 2.0);
        float d1 = min(s1, 1.0 - s1);
        float twist2 = angle + along * 0.09 - time * 0.4;
        float s2 = fract(twist2 * 2.0);
        float d2 = min(s2, 1.0 - s2);
        float strands = exp(-(d1 * 16.0) * (d1 * 16.0)) + 0.6 * exp(-(d2 * 18.0) * (d2 * 18.0));

        color = plasma + crimson * filaments * 0.55 + violet * strands * (0.6 + 0.5 * packets);
    }

    float flicker = 0.88 + 0.12 * valueNoise(vec2(time * 18.0, along * 0.05));
    color *= intensity * ends * flicker * wall;

    deOutput(deFogFade(vec4(color, 1.0)));
}
