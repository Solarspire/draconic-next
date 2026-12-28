#ifndef DRACONICNEXT_DE_FOG_GLSL
#define DRACONICNEXT_DE_FOG_GLSL

// Draconic Next world fog (docs/next/visuals.md, section 6). World pipelines define DE_FOG and carry the vanilla Fog
// bind group (DEShaders); the vertex stages pass the camera-relative position as fogPosition, and the distances are
// measured per fragment with vanilla's own spherical/cylindrical metrics, so large shapes (explosion waves, long beams)
// fog correctly across their faces. GUI pipelines leave DE_FOG undefined and the helpers pass colours through.
//   deFogBlend: alpha-blended and opaque effects (mixed toward the fog colour, like vanilla translucent geometry).
//   deFogFade:  additive (emissive) effects (emission faded toward nothing, like vanilla lightning).
//   deFogPremultiplied: premultiplied emission + coverage (the reactor beams): the emission gives way to fog colour over
//               the covered fraction, so a fogged beam ends up exactly like a fogged vanilla translucent surface.

#ifdef DE_FOG
#include <minecraft:fog.glsl>

layout(location = 7) in vec3 fogPosition;

float deFogAmount() {
    return total_fog_value(fog_spherical_distance(fogPosition), fog_cylindrical_distance(fogPosition),
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd);
}

vec4 deFogBlend(vec4 colour) {
    return vec4(mix(colour.rgb, FogColor.rgb, deFogAmount() * FogColor.a), colour.a);
}

vec4 deFogFade(vec4 colour) {
    return vec4(colour.rgb * (1.0 - deFogAmount()), colour.a);
}

vec4 deFogPremultiplied(vec4 colour) {
    return vec4(mix(colour.rgb, FogColor.rgb * colour.a, deFogAmount() * FogColor.a), colour.a);
}
#else
float deFogAmount() {
    return 0.0;
}

vec4 deFogBlend(vec4 colour) {
    return colour;
}

vec4 deFogFade(vec4 colour) {
    return colour;
}

vec4 deFogPremultiplied(vec4 colour) {
    return colour;
}
#endif

#endif
