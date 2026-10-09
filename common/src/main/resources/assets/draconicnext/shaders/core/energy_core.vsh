#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Vertex stage of the energy core sphere (DEShaders.ENERGY_CORE_FORMAT, docs/next/energy-core.md section 8).
// UV0 = sphere coordinates (u around, v pole to pole) of the rotating core, UV1 = clock, UV2 = fill, LineWidth = tier,
// Normal = the sphere normal after the pose (used for the facing / rim terms), Color alpha = forming intensity.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in float UV1;
in float UV2;
in vec3 Normal;
in float LineWidth;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 params;
out vec3 viewPosition;
out vec3 viewNormal;
// Camera-relative position, for de_fog.glsl.
out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    viewPosition = (ModelViewMat * vec4(Position, 1.0)).xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    fogPosition = Position;
    vertexColor = Color;
    texCoord0 = UV0;
    params = vec3(UV1, UV2, LineWidth);
}
