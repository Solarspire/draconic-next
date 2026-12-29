#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <draconicnext:de_static.glsl>

// Plain textured meshes in persistent buffers (de_static.glsl), for de_glow.fsh (DE_FOG: the tint is the vertex colour)
// and vanilla's rendertype_beacon_beam.fsh, which multiplies the tint (ColorModulator) in itself.
in vec3 Position;
in vec2 UV0;

out vec4 vertexColor;
out vec2 texCoord0;
#ifdef DE_FOG
out vec3 fogPosition;
#endif

void main() {
    vec3 position = deStaticPosition(Position);
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    texCoord0 = UV0;
#ifdef DE_FOG
    vertexColor = ColorModulator;
    fogPosition = position;
#else
    vertexColor = vec4(1.0);
#endif
}
