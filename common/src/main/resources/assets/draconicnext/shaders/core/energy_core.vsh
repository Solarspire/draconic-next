#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Vertex stage of the energy core sphere (DEShaders.ENERGY_CORE_FORMAT, docs/next/energy-core.md section 8).
// UV0 = sphere coordinates (u around, v pole to pole) of the rotating core, UV1 = clock, UV2 = fill, LineWidth = tier,
// Normal = the sphere normal after the pose (used for the facing / rim terms), Color alpha = forming intensity.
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
// Camera-relative position, for de_fog.glsl.
layout(location = 7) out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    viewPosition = (ModelViewMat * vec4(Position, 1.0)).xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    fogPosition = Position;
    vertexColor = Color;
    texCoord0 = UV0;
    params = vec3(UV1, UV2, LineWidth);
}
