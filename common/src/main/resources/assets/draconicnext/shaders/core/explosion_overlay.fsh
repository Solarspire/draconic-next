#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Draconic Next detonation white-out (docs/next/visuals.md), drawn over the HUD. texCoord0 = window fraction of the
// pixel (origin bottom left). params.xy = the reactor's window fraction, (-1, -1) when it is behind the camera.
// params.z = intensity, 0..1 (1 is a fully white screen). ScreenSize corrects the aspect ratio.
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

void main() {
    float intensity = clamp(params.z, 0.0, 1.0);
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    bool visible = params.x >= 0.0 && params.y >= 0.0;

    float wash = pow(intensity, 1.3);
    float glare = 0.0;
    if (visible) {
        vec2 d = (texCoord0 - params.xy) * vec2(aspect, 1.0);
        float r = length(d);
        float k = mix(10.0, 4.0, intensity);
        float bloom = 1.0 / (1.0 + pow(r * k, 2.0));
        float angle = atan(d.y, d.x);
        float rays = pow(abs(cos(angle * 3.0)), 48.0) * exp(-r * 3.0);
        float streak = exp(-(d.y * 40.0) * (d.y * 40.0)) * exp(-abs(d.x) * 2.5);
        float onset = smoothstep(0.0, 0.08, intensity);
        glare = onset * (bloom + 0.6 * rays + 0.5 * streak);
    }

    float alpha = clamp(max(wash, glare), 0.0, 1.0);
    vec3 colour = mix(vec3(1.0, 0.93, 0.82), vec3(1.0), intensity);
    deOutput(vec4(colour, alpha));
}
