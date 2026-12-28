#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next guardian shield (docs/next/visuals.md). params.x = time in seconds, seamless on a 300 s wrap.
// vertexColor.rgb = base colour chosen by the renderer (immune, normal, Chaos Crystal charge).
//
// Body (DE_SHIELD_BODY, world pipeline, FXN + DE_INFLATE): a drifting cell lattice with scan fronts and a rim glow on a
// shell pushed just outside the model. vertexColor.a = half the shield strength (0..2). texCoord0 is the model's own
// texture UV: Sampler0 (the guardian skin) masks the shell to the model's cutout and Sampler1 (the eye glow) keeps the
// eyes clear.
// Flat (DE_SHIELD_FLAT, world pipeline without shaders enabled): the same masked shell in the vertex colour.
// Bar (DE_SHIELD_BAR, boss bar shield lane, GUI pipeline): pulses rippling outward from the middle of the lane, cut off
// at the fill fraction params.y. vertexColor.a = strength (1 normal).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
#ifdef DE_NORMAL
layout(location = 3) in vec3 viewPosition;
layout(location = 4) in vec3 viewNormal;
#endif

#if defined(DE_SHIELD_BODY) || defined(DE_SHIELD_FLAT)
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
#endif

#include <draconicnext:de_output.glsl>

#if defined(DE_SHIELD_BODY) || defined(DE_SHIELD_FLAT)
// Coverage left by the model's cutout (entity_cutout drops alpha below 0.1) and the eye glow; discards the holes.
float modelMask(vec2 uv) {
    if (texture(Sampler0, uv).a < 0.1) {
        discard;
    }
    return 1.0 - texture(Sampler1, uv).a;
}
#endif

#ifdef DE_SHIELD_BAR
void main() {
    float time = params.x;
    float fill = params.y;
    vec2 uv = texCoord0;
    if (uv.x > fill) {
        discard;
    }
    // Three pulses 2 s apart, each running 1 unit/s from just inside the lane's centre (-1) out past its ends (5);
    // r is the distance from a point a third of the way down the middle of the lane, 5 units across half the lane.
    float r = length(uv - vec2(0.5, 0.35)) * 5.0;
    // Fine grain breaking the pulse fronts up (drifting 1/75 unit per s: 4 units, one period, per wrap).
    float wobble = 0.5 * deFbm(vec3(uv * vec2(64.0, 16.0), time / 75.0), vec3(64.0, 16.0, 4.0), 4);
    float gap = 9.0;
    for (int k = 0; k < 3; k++) {
        float front = mod(time + 2.0 * float(k), 6.0) - 1.0 + wobble;
        gap = min(gap, abs(r - front));
    }
    // Sharp crest with a long soft tail; never quite empty.
    float pulse = max(0.1, exp(-2.2 * sqrt(gap)));
    float alpha = clamp(2.0 * pulse * vertexColor.a, 0.0, 1.0);
    deOutput(vec4(vertexColor.rgb, alpha));
}
#elif defined(DE_SHIELD_FLAT)
void main() {
    float mask = modelMask(texCoord0);
    deOutput(deFogBlend(vec4(vertexColor.rgb, vertexColor.a * mask)));
}
#else
void main() {
    float time = params.x;
    vec2 uv = texCoord0;
    vec3 base = vertexColor.rgb;
    float strength = vertexColor.a * 2.0;
    float mask = 1.0;
#ifdef DE_SHIELD_BODY
    mask = modelMask(uv);
#endif

    // Cell lattice: 14 cells per UV unit, each feature point circling once every 12 s.
    vec2 cells = deCells(uv * 14.0, vec2(14.0), time / 12.0);
    float edges = 1.0 - smoothstep(0.0, 0.16, cells.y - cells.x);

    // Slow swell over the lattice (noise time axis: 0.2 per s, period 6 -> 60 per 300 s).
    float swell = 0.5 + 0.5 * deFbm(vec3(uv * 5.0, time * 0.2), vec3(5.0, 5.0, 6.0), 3);

    // Two scan fronts per 4 s cycle sweeping diagonally.
    float sweep = fract((uv.x * 0.7 + uv.y * 0.3) * 2.0 - time / 4.0);
    float front = exp(-pow((sweep - 0.5) * 9.0, 2.0));

    // Sparkles: a cell-sized hash that flares briefly (re-rolled every 0.5 s).
    vec2 sparkCell = deWrap(floor(uv * 40.0), vec2(40.0));
    float slot = deWrap(vec2(floor(time * 2.0), 0.0), vec2(600.0, 1.0)).x;
    float spark = step(0.985, deHash(vec3(sparkCell, slot), 0x4F1BBCDCu)) * (1.0 - fract(time * 2.0));
    spark *= 1.0 - smoothstep(0.1, 0.5, length(fract(uv * 40.0) - 0.5));

    // Rim: the shell brightens where it turns away from the viewer, so the whole body reads as one bubble even on
    // faces too small to show a cell edge.
    float rim = 0.0;
#ifdef DE_NORMAL
    float facing = abs(dot(normalize(viewNormal), normalize(-viewPosition)));
    rim = pow(1.0 - facing, 2.5);
#endif

    float glow = 0.16 + 0.55 * edges * (0.45 + 0.55 * swell) + 0.45 * front * (0.6 + 0.4 * swell) + 0.6 * spark + 0.35 * rim;
    float alpha = clamp(glow * strength, 0.0, 1.0) * mask;
    if (alpha <= 0.004) {
        discard;
    }
    vec3 colour = base * (0.75 + 0.5 * edges);
    colour = mix(colour, vec3(1.0), clamp(0.3 * front + 0.4 * spark + 0.2 * rim, 0.0, 0.5));
    deOutput(deFogBlend(vec4(colour, alpha)));
}
#endif
