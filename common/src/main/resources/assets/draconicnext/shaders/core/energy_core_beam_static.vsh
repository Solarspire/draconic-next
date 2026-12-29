#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <draconicnext:de_static.glsl>

// energy_core_beam.vsh for the conduits of a formed core in a persistent buffer (de_static.glsl), baked relative to the
// core block: LineWidth = 8 * axis + tube seed, Color alpha = brightness along the tube; params = clock, pulse phase,
// 0.99 * activity. The transform only translates.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;
in float LineWidth;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 params;
out vec3 viewPosition;
out vec3 viewNormal;
flat out vec3 viewAxis;
out vec3 fogPosition;

void main() {
    vec3 position = deStaticPosition(Position);
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    viewPosition = (ModelViewMat * vec4(position, 1.0)).xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    float axis = floor(LineWidth / 8.0);
    viewAxis = mat3(ModelViewMat) * (axis < 0.5 ? vec3(1.0, 0.0, 0.0) : axis < 1.5 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
    fogPosition = position;
    vertexColor = Color * ColorModulator;
    texCoord0 = UV0;
    params = deStaticParams() + vec3(0.0, 0.0, LineWidth);
}
