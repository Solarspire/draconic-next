#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>
#include <draconicnext:de_reactor_beam.glsl>

// Draconic Next injector beam (docs/next/visuals.md, section 4): a column of flame licking up from the injector into the
// core. The flame is solid at the injector and breaks into tongues further along (its cut-off rises with distance), the
// tongues race toward the core, and the heart of the column, where the eye looks through the most flame, burns
// yellow-white. Premultiplied output like reactor_beam_i. Inputs: de_reactor_beam.glsl.
#include <draconicnext:de_output.glsl>

void main() {
    DeBeam b = deBeam();
    float time = b.time;

    // Tongues climb at 6.4 blocks per time unit (y = 1.5 per block, 192 per wrap) with a slow twist (3 turns per wrap).
    float a = b.around + time * 0.15;
    float y = b.dist * 1.5 - time * 9.6;
    float z = time;

    vec3 pw = vec3(a * 3.0, y * 0.5, z);
    float sway = deFastFbm(pw, vec3(3.0, 8.0, 5.0), 3, 31u);

    vec3 pm = vec3(a * 6.0 + sway * 1.5, y + sway * 1.2, z);
    float flame = 0.5 + 0.5 * deFastFbm(pm, vec3(6.0, 16.0, 5.0), 5, 37u);
    // The cut-off rises along the beam: solid fire at the injector, separate tongues toward the core.
    float cut = mix(0.24, 0.6, smoothstep(0.0, 0.9, b.span));
    float body = smoothstep(cut - 0.08, cut + 0.16, flame);
    float core = smoothstep(cut + 0.1, cut + 0.36, flame);

    // Heat: hotter in the heart of the column and near the injector.
    float heat = clamp(body * (0.45 + 0.55 * b.facing) * (1.0 - 0.3 * b.span) + 0.45 * core, 0.0, 1.0);
    vec3 colour = heat < 0.5 ? mix(vec3(0.75, 0.12, 0.01), vec3(1.0, 0.45, 0.06), heat * 2.0)
                             : mix(vec3(1.0, 0.45, 0.06), vec3(1.0, 0.9, 0.6), heat * 2.0 - 1.0);

    float emission = 0.03 + 1.1 * body + 0.5 * core;
    float coverage = 0.02 + 0.2 * body;
    float fade = deBeamEdge(b) * deBeamEnds(b) * (0.35 + 0.65 * b.power) * b.startup;
    if (fade <= 0.003) {
        discard;
    }
    deOutput(deFogPremultiplied(vec4(colour * emission, clamp(coverage, 0.0, 1.0)) * fade));
}
