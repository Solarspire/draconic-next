#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>
#include <draconicnext:de_reactor_beam.glsl>

// Draconic Next stabilizer field beam (docs/next/visuals.md, section 4): churning ice-blue plasma swirling down the cone
// into the core. Turbulent smoke (warped noise) streams along the flow while turning around the axis; bright streaks
// ride its densest folds, dark teal gaps open between them, and now and then an amber wisp is dragged along.
// Output is premultiplied: emission in rgb, coverage (the smoke dimming what lies behind) in alpha.
// Inputs: de_reactor_beam.glsl.
#include <draconicnext:de_output.glsl>

void main() {
    DeBeam b = deBeam();
    float time = b.time;

    // Swirl a quarter turn per time unit (5 turns per wrap), twisting 0.12 turn per block toward the core.
    float a = b.around - time * 0.25 + b.dist * 0.12;
    // Flow toward the core at 4.8 blocks per time unit (96 per wrap); evolution 0.5 per unit (10 per wrap).
    float y = b.dist - time * 4.8;
    float z = time * 0.5;

    // Currents: 3 cells around, one per two blocks along.
    vec3 pw = vec3(a * 3.0, y * 0.5, z);
    vec3 periodW = vec3(3.0, 8.0, 5.0);
    vec2 warp = vec2(deFastFbm(pw, periodW, 3, 3u), deFastFbm(pw + vec3(0.0, 3.3, 1.7), periodW, 3, 5u));

    // Smoke: 6 cells around, one per block along, pushed about by the currents.
    vec3 pm = vec3(a * 6.0 + warp.x * 1.5, y + warp.y * 1.6, z);
    float smoke = 0.5 + 0.5 * deFastFbm(pm, vec3(6.0, 16.0, 5.0), 5, 7u);
    // Streaks: the same flow stretched 4:1 along the beam (16 around, half a cell per block).
    vec3 ps = vec3(a * 16.0 + warp.x * 4.0, y * 0.5 + warp.y * 0.8, z);
    float streakNoise = deFastFbm(ps, vec3(16.0, 8.0, 5.0), 3, 9u);
    float streaks = pow(max(0.0, 1.0 - abs(streakNoise)), 6.0);

    // Amber wisps: a sparse, slow mask (2 around, one per four blocks along).
    float ember = deFastFbm(vec3(a * 2.0 + warp.x * 0.5, y * 0.25 + warp.y * 0.4, z * 0.5), vec3(2.0, 4.0, 5.0), 3, 13u);
    float wisps = smoothstep(0.44, 0.66, ember) * smoothstep(0.55, 0.8, smoke);

    float body = smoothstep(0.32, 0.78, smoke);
    float bright = smoothstep(0.62, 0.9, smoke);
    float sheen = streaks * (0.25 + 0.75 * body);

    vec3 gap = vec3(0.0, 0.04, 0.09);
    vec3 teal = vec3(0.0, 0.36, 0.7);
    vec3 ice = vec3(0.24, 0.78, 1.0);
    vec3 white = vec3(0.92, 0.98, 1.0);
    vec3 colour = mix(mix(gap, teal, body), ice, bright);
    colour = mix(colour, white, clamp(sheen * 1.1 + bright * bright * 0.25, 0.0, 1.0));
    colour = mix(colour, mix(vec3(0.85, 0.3, 0.04), vec3(1.0, 0.66, 0.24), bright), wisps * 0.85);

    // Emission: gaps barely glow, the dense folds and streaks do; energy gathers toward the core.
    float emission = (0.1 + 0.6 * body + 0.4 * bright + 0.55 * sheen + 0.6 * wisps) * (0.85 + 0.35 * b.span);
    float coverage = 0.14 + 0.32 * body + 0.2 * sheen;
    // Dissolve into the core: vertex green is the share of the length (at the core end) over which the beam fades out,
    // reaching nothing just before the sphere so the cone never visibly cuts into it.
    float coreFade = vertexColor.g;
    float dissolve = coreFade > 0.0 ? smoothstep(coreFade * 0.12, coreFade, 1.0 - b.span) : 1.0;
    float fade = deBeamEdge(b) * deBeamEnds(b) * dissolve * (0.3 + 0.7 * b.power) * b.startup;
    if (fade <= 0.003) {
        discard;
    }
    deOutput(deFogPremultiplied(vec4(colour * emission, clamp(coverage, 0.0, 1.0)) * fade));
}
