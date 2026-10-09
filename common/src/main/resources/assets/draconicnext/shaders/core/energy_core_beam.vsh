#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Vertex stage of the energy core stabilizer conduits (energy_core_beam.fsh, EnergyCoreBeams; DEShaders.FX3N layout).
// Besides the usual de_fx outputs it hands the fragment stage the conduit axis in view space: the stabilizers sit on the
// world axes, so the axis travels as an index inside LineWidth (floor(LineWidth) / 8 = 0 X, 1 Y, 2 Z).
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
flat out vec3 viewAxis;
// Camera-relative position, for de_fog.glsl.
out vec3 fogPosition;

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
