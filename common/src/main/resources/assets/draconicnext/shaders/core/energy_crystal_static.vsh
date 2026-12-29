#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <draconicnext:de_static.glsl>

// de_fx.vsh for the energy crystal bodies in persistent buffers (de_static.glsl): params = time, distance fade, tier.
in vec3 Position;
in vec2 UV0;

out vec2 texCoord0;
out vec3 params;
out vec3 viewPosition;
out vec3 fogPosition;

void main() {
    vec3 position = deStaticPosition(Position);
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    viewPosition = (ModelViewMat * vec4(position, 1.0)).xyz;
    fogPosition = position;
    texCoord0 = UV0;
    params = deStaticParams();
}
