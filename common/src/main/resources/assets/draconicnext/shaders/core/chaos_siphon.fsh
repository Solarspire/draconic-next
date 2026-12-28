#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_fog.glsl>

// Draconic Next chaos siphon: the column the Chaos Guardian draws from the arena's Chaos Crystal while it charges an
// attack. A dark void core inside a crackling shell of lightning, with rings climbing toward the guardian.
// Drawn on two nested tubes. texCoord0.x = angle around the tube (0..1), texCoord0.y = blocks from the crystal.
// vertexColor.r = pulse (1 right after a charge pulse, falling to 0), vertexColor.g = view facing
// (0.5 + 0.5 * dot(normal, toCamera)), vertexColor.b = layer (0 void core, 1 lightning shell).
// params.x = time in seconds (wrapped), params.y = column length in blocks, params.z = charge progress (0..1).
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

// Angular position (turns) of one lightning arc as it climbs the shell; re-rolled on every strike.
float arcAngle(float along, float strike, float seed) {
    float a = hash12(vec2(strike, seed + 4.1));
    a += (valueNoise(vec2(along * 0.3, strike * 7.31 + seed)) - 0.5) * 0.6;
    a += (valueNoise(vec2(along * 1.3, strike * 3.17 + seed * 2.0)) - 0.5) * 0.22;
    a += (valueNoise(vec2(along * 4.5, strike * 1.93 + seed * 3.0)) - 0.5) * 0.06;
    return a;
}

void main() {
    float angle = texCoord0.x;
    float along = texCoord0.y;
    float time = params.x;
    float len = max(params.y, 0.001);
    float charge = clamp(params.z, 0.0, 1.0);
    float pulse = vertexColor.r;

    float signedFacing = vertexColor.g * 2.0 - 1.0;
    float facing = abs(signedFacing);
    float edge = 1.0 - facing;
    float wall = signedFacing >= 0.0 ? 1.0 : 0.5;
    bool core = vertexColor.b < 0.5;

    float ends = smoothstep(0.0, 1.5, along) * smoothstep(0.0, 3.0, len - along);

    vec3 voidColor = vec3(0.03, 0.0, 0.06);
    vec3 violet = vec3(0.62, 0.18, 1.0);
    vec3 arcColor = vec3(0.75, 0.95, 1.0);

    // Each charge pulse launches a bright front up the column.
    float front = (1.0 - pulse) * len * 1.15;
    float surgeDistance = (along - front) * 0.6;
    float surge = exp(-surgeDistance * surgeDistance) * pulse;

    vec3 color;
    float alpha;
    if (core) {
        // Void core: nearly opaque darkness whose silhouette burns violet.
        float rim = pow(edge, 3.0);
        float throb = 0.5 + 0.5 * sin(along * 0.7 - time * 3.0);
        vec3 glow = violet * (rim * (1.1 + 0.9 * charge) + surge * 1.2 + throb * rim * 0.4);
        float glowAlpha = clamp(max(glow.r, max(glow.g, glow.b)), 0.0, 1.0);
        color = mix(voidColor, glow / max(glowAlpha, 0.001), glowAlpha);
        alpha = max(0.82 + 0.13 * charge, glowAlpha) * wall;
    } else {
        // Rings climbing the shell, faster as the charge builds.
        float climb = along * 0.22 - time * (0.8 + 1.6 * charge);
        float ring = pow(0.5 + 0.5 * cos(fract(climb) * 6.28318530718), 24.0);

        // Lightning arcs crawling over the shell, re-striking about 11 times a second.
        float strike = floor(time * 11.0);
        float arcs = 0.0;
        for (int i = 0; i < 4; i++) {
            float seed = float(i) * 13.7;
            float visible = step(1.0 - (0.4 + 0.6 * charge), hash12(vec2(strike, seed)));
            float d = fract(angle - arcAngle(along, strike, seed) + 0.5) - 0.5;
            arcs += (exp(-d * d * 5200.0) + 0.3 * exp(-d * d * 300.0)) * visible;
        }
        arcs *= smoothstep(0.0, 0.25, valueNoise(vec2(along * 0.5 + strike, strike)));

        // A faint shell of charged haze, thickest at the silhouette.
        float haze = (0.08 + 0.5 * pow(edge, 2.0)) * (0.3 + 0.7 * charge);

        vec3 glow = violet * (ring * 0.7 + surge * 1.4 + haze) + arcColor * arcs * (0.9 + 0.6 * charge);
        alpha = clamp(max(glow.r, max(glow.g, glow.b)), 0.0, 1.0);
        color = glow / max(alpha, 0.001);
        alpha *= wall;
    }

    deOutput(deFogBlend(vec4(color, alpha * ends * (0.6 + 0.4 * charge))));
}
