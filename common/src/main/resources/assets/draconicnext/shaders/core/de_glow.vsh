#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Additive glow sprites, beams and shells (DERenderTypes.glow) on the vanilla block vertex format; the light and normal
// slots are ignored (glows are full bright).
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;
// Camera-relative position, for de_fog.glsl.
layout(location = 7) out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    fogPosition = Position;
    vertexColor = Color;
    texCoord0 = UV0;
}
