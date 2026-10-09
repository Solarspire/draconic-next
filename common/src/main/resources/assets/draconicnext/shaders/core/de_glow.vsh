#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Additive glow sprites, beams and shells (DERenderTypes.glow) on the vanilla block vertex format; the light and normal
// slots are ignored (glows are full bright).
in vec3 Position;
in vec4 Color;
in vec2 UV0;

out vec4 vertexColor;
out vec2 texCoord0;
// Camera-relative position, for de_fog.glsl.
out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    fogPosition = Position;
    vertexColor = Color;
    texCoord0 = UV0;
}
