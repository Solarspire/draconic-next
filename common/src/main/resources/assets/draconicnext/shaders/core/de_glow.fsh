#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_fog.glsl>

// Additive glow (docs/next/visuals.md, section 9): texture x vertex colour, blended SRC_ALPHA, ONE, so a dark tint adds
// a little light instead of darkening what lies behind it. Emission fades into fog like vanilla lightning.
uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;

#include <draconicnext:de_output.glsl>

void main() {
    vec4 colour = texture(Sampler0, texCoord0) * vertexColor;
    if (colour.a < 0.004) {
        discard;
    }
    deOutput(deFogFade(colour));
}
