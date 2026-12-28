#ifndef DRACONICNEXT_DE_OUTPUT_GLSL
#define DRACONICNEXT_DE_OUTPUT_GLSL

// Draconic Next fragment output, with improved transparency (order-independent transparency, OIT) support. Every
// translucent world pipeline also has an OIT pipeline set (DEShaders.translucent): the same shader compiled for the three
// OIT phases. The depth bounds and transmittance phases (OIT_ALPHA_ONLY) only see the coverage; the accumulate phase
// weighs the colour by the transmittance in front of it. Blend modes:
//   (default)         alpha blended: rgb straight, alpha = coverage.
//   OIT_ADDITIVE      additive (SRC_ALPHA, ONE): rgb * alpha is added, nothing is occluded.
//   DE_PREMULTIPLIED  premultiplied emission + coverage (ONE, ONE_MINUS_SRC_ALPHA): rgb is added as is, alpha occludes.
// Without OIT (the classic pipelines, GUI) deOutput writes the colour unchanged.
#include <minecraft:oit.glsl>

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

void deOutput(vec4 colour) {
#if defined(OIT_ALPHA_ONLY)
    executeAlphaOnlyPhase(gl_FragCoord.z, colour.a);
#elif defined(OIT_ACCUMULATE) && defined(DE_PREMULTIPLIED)
#ifdef RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE
    gl_FragDepth = gl_FragCoord.z;
#endif
    fragColor = colour * sampleTransmittance(ivec2(gl_FragCoord.xy), normalizeDepth(gl_FragCoord.z), 1.0 - colour.a);
#elif defined(OIT_ACCUMULATE)
    fragColor = sampleColorForAccumulation(colour);
#else
    fragColor = colour;
#endif
}

#endif
