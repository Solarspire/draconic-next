#ifndef DRACONICNEXT_DE_REACTOR_BEAM_GLSL
#define DRACONICNEXT_DE_REACTOR_BEAM_GLSL

// Shared inputs of the reactor beam shaders (reactor_beam_e/i/o, docs/next/visuals.md section 4). The beam is one closed
// tube from the component to just inside the core (ReactorRendering.shaderBeam): 32 sides, u = side / 32 exactly, so
// every term below that is periodic in `around` closes without a seam.
//   texCoord0.x = around the tube, 0..1.      texCoord0.y = distance from the component's emitter, in blocks.
//   vertexColor.r = 0 at the component end, 1 at the core end.
//   params.x = time in units of 50 ticks, seamless on a 20 unit wrap.  params.y = power 0..1.  params.z = startup 0..1.
//   viewNormal = outward tube normal (DE_NORMAL); the silhouette fades with it.
// The beam shaders write premultiplied colour (emission in rgb, coverage in alpha; TRANSLUCENT_PREMULTIPLIED_ALPHA).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;
#ifdef DE_NORMAL
layout(location = 4) in vec3 viewNormal;
#endif

struct DeBeam {
    float around;
    float dist;
    float span;
    float time;
    float power;
    float startup;
    float facing;
};

DeBeam deBeam() {
    DeBeam b;
    b.around = texCoord0.x;
    b.dist = texCoord0.y;
    b.span = clamp(vertexColor.r, 0.0, 1.0);
    b.time = params.x;
    b.power = clamp(params.y, 0.0, 1.0);
    b.startup = clamp(params.z, 0.0, 1.0);
#ifdef DE_NORMAL
    b.facing = clamp(abs(dot(normalize(viewNormal), normalize(-viewPosition))), 0.0, 1.0);
#else
    b.facing = 1.0;
#endif
    return b;
}

// Soft edges: the tube fades toward its silhouette, so the beam reads as a glowing volume, not a shell.
float deBeamEdge(DeBeam b) {
    return smoothstep(0.0, 0.55, b.facing);
}

// Fades in out of the emitter (over the first block) and softens where the beam sinks into the core.
float deBeamEnds(DeBeam b) {
    return smoothstep(0.35, 1.1, b.dist) * (1.0 - 0.75 * smoothstep(0.72, 1.0, b.span));
}

#endif
