#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next stabilizer conduit (docs/next/energy-core.md section 8): a round tube from a stabilizer's emitter face
// into the energy core, in the core's own charge colour, shaded as a glowing volume. Every fragment of the tube's
// near side follows its view ray through the cylinder: the ray's closest approach to the axis (impact parameter b, in
// tube radii) and how long it stays inside (longer when looking along the tube) give a soft glow sheath, a white-hot
// filament on the axis and a thin bright wall at the silhouette, so the tube reads as a solid beam from any side,
// close up and end-on. Three helical strands wind round the surface (dimmer on the far side, seen through the glow);
// energy pulses (a sharp head with a long tail) run from the stabilizer into the core and swell the glow as they pass.
// Additive, both faces drawn; drawn by EnergyCoreBeams.
//
// texCoord0.x = around the tube (exactly 0..1), texCoord0.y = distance from the stabilizer in pulse spacings.
// vertexColor.rgb = core charge colour, vertexColor.a = brightness (forming intensity, emergence and the dissolve
// toward the core). viewNormal = surface normal, viewAxis = tube axis (both view space, energy_core_beam.vsh).
// params.x = clock in seconds, seamless on a 240 s wrap (every clock term repeats a whole number of times per wrap).
// params.y = pulse phase in pulses (advanced on the CPU with the energy flow; wraps on 256 pulses).
// params.z = 8 * axis + tube seed + 0.99 * activity (activity 0..1 from fill and flow).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;
layout(location = 4) in vec3 viewNormal;
layout(location = 5) flat in vec3 viewAxis;

#include <draconicnext:de_output.glsl>

// Glow sheath and filament radii, in tube radii.
const float SHEATH = 0.75;
const float FILAMENT = 0.2;

// One pulse per unit of u: the head sits at fract(u) = 0.8 (sharp front toward the core), the tail trails behind.
float pulseShape(float u) {
    float d = fract(u) - 0.8;
    return d > 0.0 ? exp(-d * d * 400.0) : exp(-d * d * 22.0);
}

// Pulse strength: each pulse has its own brightness, and at low activity some are skipped (a dim echo stays).
float pulseAt(float u, float activity, float seed) {
    float id = mod(floor(u), 256.0);
    float h = deHash(vec2(id, seed), 0x68E31DA4u);
    float present = step(h, 0.4 + 0.6 * activity);
    return pulseShape(u) * mix(0.18, 1.0, present) * (0.7 + 0.3 * fract(h * 7.31));
}

void main() {
    float clock = params.x;
    float phase = params.y;
    float code = floor(params.z);
    float activity = clamp((params.z - code) / 0.99, 0.0, 1.0);
    float seed = mod(code, 8.0);
    vec3 charge = vertexColor.rgb;
    float fade = clamp(vertexColor.a, 0.0, 1.0);
    float around = texCoord0.x;
    float v = texCoord0.y;

    vec3 view = normalize(-viewPosition);
    vec3 normal = normalize(viewNormal);
    vec3 axis = normalize(viewAxis);
    float facing = dot(normal, view);
    float pulse = pulseAt(v - phase, activity, seed);
    float swell = 1.0 + 0.3 * pulse;

    // Helical strands on the surface: two turns per pulse spacing, drifting round once every 4 s (60 per wrap).
    float strands = 0.0;
    for (int k = 0; k < 3; k++) {
        float x = around + 2.0 * v - clock / 4.0 + float(k) / 3.0;
        float d = abs(fract(x + 0.5) - 0.5);
        float w = 0.035 + fwidth(x);
        strands += exp(-(d * d) / (w * w));
    }
    float strandLight = 0.15 + 0.1 * activity + 0.4 * pulse;

    vec3 colour;
    if (facing > 0.0) {
        // The view ray through this point of the near wall, in the tube's cross-section.
        float alongView = dot(view, axis);
        float across = sqrt(max(1.0 - alongView * alongView, 1.0E-4));
        float entry = clamp(dot(normal, view) / across, -1.0, 1.0);
        float b = sqrt(max(1.0 - entry * entry, 0.0));
        // Path length factor: the chord at b, longer when looking along the tube (capped end-on).
        float depth = min(1.0 / across, 3.0);
        float sheathR = SHEATH * swell;
        float sheath = sqrt(max(1.0 - (b * b) / (sheathR * sheathR), 0.0)) * depth;
        float body = sqrt(max(1.0 - b * b, 0.0)) * depth;
        // Filament: shimmering 6 times a second (1440 per wrap).
        float shimmer = 0.85 + 0.15 * sin(DE_TAU * (v * 5.0 - clock * 6.0));
        float filament = exp(-(b * b) / (FILAMENT * FILAMENT * swell * swell)) * sqrt(depth) * shimmer;
        // Thin bright wall at the silhouette.
        float wall = pow(1.0 - facing, 5.0);
        colour = charge * (body * 0.16 + sheath * (0.42 + 0.16 * activity + 0.6 * pulse) + wall * (0.35 + 0.3 * pulse))
                + mix(charge, vec3(1.0), 0.55) * filament * (0.75 + 0.25 * activity + 1.3 * pulse)
                + mix(charge, vec3(1.0), 0.25) * strands * strandLight;
    } else {
        // Far wall: only the strands, seen through the glow.
        colour = mix(charge, vec3(1.0), 0.15) * strands * strandLight * 0.4;
    }
    deOutput(deFogFade(vec4(colour * pow(fade, 1.2), 1.0)));
}
