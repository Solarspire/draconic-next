#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next containment field (docs/next/visuals.md, section 4): a soft corona hugging the core. Glow gathers toward
// the silhouette (where the eye looks through the most field) and fades to nothing exactly at it, with slow aurora-like
// shimmer drifting through; also the Ender Energy Manipulator shimmer. texCoord0 = sphere UV. params.x = time,
// seamless on a 1500 unit wrap. params.y = field power: about 0.75 full, 0.15 weak, 0.05 failed, below zero fading out.
// Facing: the view space normal on world pipelines (DE_NORMAL), vertex red in the GUI (written by guiSphere).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;
#ifdef DE_NORMAL
layout(location = 4) in vec3 viewNormal;
#endif

#include <draconicnext:de_output.glsl>

float facing() {
#ifdef DE_NORMAL
    return clamp(abs(dot(normalize(viewNormal), normalize(-viewPosition))), 0.0, 1.0);
#else
    return clamp(vertexColor.r, 0.0, 1.0);
#endif
}

void main() {
    float time = params.x;
    float power = params.y;
    float strength = clamp((power - 0.05) / 0.7, 0.0, 1.0);
    float visibility = smoothstep(-0.2, 0.15, power);
    if (visibility <= 0.0) {
        discard;
    }
    float mu = facing();

    float lon = texCoord0.x * DE_TAU;
    float lat = texCoord0.y * 3.14159265;
    vec3 s = vec3(cos(lon) * sin(lat), cos(lat), sin(lon) * sin(lat));

    // Shimmer: time axis 0.05 per unit (75 per wrap, period 25).
    float w = time * 0.05;
    vec4 period = vec4(64.0, 64.0, 64.0, 25.0);
    float drift = deFbm4(vec4(s * 1.8, w), period, 2, 131u);
    float shimmer = 0.5 + 0.5 * deFbm4(vec4(s * 3.5 + drift, w * 2.0), period, 3, 149u);
    shimmer = smoothstep(0.2, 0.85, shimmer);

    // Corona: x is the distance from the centre of the shell's disc as a fraction of its radius. The core's limb is at
    // CORE_EDGE (the shell is 1.2 times the core); the glow peaks there, falls smoothly to nothing at the shell's
    // silhouette, and thins to a faint veil over the face of the core.
    const float CORE_EDGE = 1.0 / 1.2;
    float x = sqrt(max(0.0, 1.0 - mu * mu));
    float outside = 1.0 - smoothstep(CORE_EDGE, 1.0, x);
    float inside = smoothstep(0.7 * CORE_EDGE, CORE_EDGE, x);
    float rim = x > CORE_EDGE ? outside * outside : inside * inside;
    float glow = (0.04 + 0.75 * rim) * (0.45 + 0.8 * shimmer);
    glow *= 0.3 + 0.7 * strength;

    vec3 weak = vec3(1.0, 0.25, 0.38);
    vec3 steady = vec3(0.5, 0.42, 1.0);
    vec3 full = vec3(0.4, 0.82, 1.0);
    vec3 colour = deRamp3(strength, weak, steady, full);
    colour = mix(colour, vec3(0.92, 0.98, 1.0), 0.3 * shimmer * rim * strength);

    float alpha = clamp(glow, 0.0, 1.0) * visibility;
    if (alpha <= 0.002) {
        discard;
    }
    deOutput(deFogFade(vec4(colour, alpha)));
}
