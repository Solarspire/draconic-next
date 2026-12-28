#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Vertex stage of the energy core stabilizer conduits (energy_core_beam.fsh, EnergyCoreBeams; DEShaders.FX3N layout).
// Besides the usual de_fx outputs it hands the fragment stage the conduit axis in view space: the stabilizers sit on the
// world axes, so the axis travels as an index inside LineWidth (floor(LineWidth) / 8 = 0 X, 1 Y, 2 Z).
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in float UV1;
layout(location = 4) in float UV2;
layout(location = 6) in vec3 Normal;
layout(location = 5) in float LineWidth;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;
layout(location = 2) out vec3 params;
layout(location = 3) out vec3 viewPosition;
layout(location = 4) out vec3 viewNormal;
layout(location = 5) flat out vec3 viewAxis;
// Camera-relative position, for de_fog.glsl.
layout(location = 7) out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    viewPosition = (ModelViewMat * vec4(Position, 1.0)).xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    float axis = floor(floor(LineWidth) / 8.0);
    viewAxis = mat3(ModelViewMat) * (axis < 0.5 ? vec3(1.0, 0.0, 0.0) : axis < 1.5 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
    fogPosition = Position;
    vertexColor = Color;
    texCoord0 = UV0;
    params = vec3(UV1, UV2, LineWidth);
}
