#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <draconicnext:de_static.glsl>

// energy_core.vsh for the unit sphere in a persistent buffer (de_static.glsl): params = clock, fill, tier. The normal of
// a unit sphere is its position.
in vec3 Position;
in vec2 UV0;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 params;
out vec3 viewPosition;
out vec3 viewNormal;
out vec3 fogPosition;

void main() {
    vec3 position = deStaticPosition(Position);
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    viewPosition = (ModelViewMat * vec4(position, 1.0)).xyz;
    viewNormal = mat3(ModelViewMat) * deStaticNormal(Position);
    fogPosition = position;
    vertexColor = ColorModulator;
    texCoord0 = UV0;
    params = deStaticParams();
}
