#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>
#include <draconicnext:de_reactor_beam.glsl>

// Draconic Next extraction beam (docs/next/visuals.md, section 4): the field beam's churning plasma running hot and
// outward: amber and gold streams drawn out of the core toward the stabilizer, swirling against the field beam around
// it. Premultiplied output like reactor_beam_i. Inputs: de_reactor_beam.glsl (power = extraction level).
#include <draconicnext:de_output.glsl>

void main() {
    DeBeam b = deBeam();
    float time = b.time;

    // Counter-swirl (0.35 turn per unit, 7 per wrap); outward flow at 6.4 blocks per unit (128 per wrap).
    float a = b.around + time * 0.35 - b.dist * 0.1;
    float y = b.dist + time * 6.4;
    float z = time * 0.75;

    vec3 pw = vec3(a * 3.0, y * 0.5, z);
    vec3 periodW = vec3(3.0, 8.0, 5.0);
    vec2 warp = vec2(deFastFbm(pw, periodW, 3, 17u), deFastFbm(pw + vec3(0.0, 2.9, 3.1), periodW, 3, 19u));

    vec3 pm = vec3(a * 5.0 + warp.x * 1.4, y * 1.25 + warp.y * 1.6, z);
    float smoke = 0.5 + 0.5 * deFastFbm(pm, vec3(5.0, 20.0, 5.0), 5, 23u);
    vec3 ps = vec3(a * 12.0 + warp.x * 3.0, y * 0.5 + warp.y * 0.8, z);
    float streaks = pow(max(0.0, 1.0 - abs(deFastFbm(ps, vec3(12.0, 8.0, 5.0), 3, 29u))), 6.0);

    float body = smoothstep(0.45, 0.8, smoke);
    float bright = smoothstep(0.66, 0.92, smoke);
    float sheen = streaks * body;

    vec3 gap = vec3(0.1, 0.025, 0.005);
    vec3 amber = vec3(1.0, 0.46, 0.08);
    vec3 gold = vec3(1.0, 0.74, 0.3);
    vec3 white = vec3(1.0, 0.95, 0.84);
    vec3 colour = mix(mix(gap, amber, body), gold, bright);
    colour = mix(colour, white, clamp(sheen * 1.1 + bright * bright * 0.3, 0.0, 1.0));

    // Hottest where it leaves the core; flickers with the draw (4 cycles per unit).
    float flicker = 0.9 + 0.1 * sin(DE_TAU * time * 4.0);
    float emission = (0.3 * body + 0.6 * bright + 0.5 * sheen) * (0.8 + 0.45 * b.span) * flicker;
    float coverage = 0.02 + 0.08 * body;
    float fade = deBeamEdge(b) * deBeamEnds(b) * (0.25 + 0.75 * b.power) * b.startup;
    if (fade <= 0.003) {
        discard;
    }
    deOutput(deFogPremultiplied(vec4(colour * emission, clamp(coverage, 0.0, 1.0)) * fade));
}
