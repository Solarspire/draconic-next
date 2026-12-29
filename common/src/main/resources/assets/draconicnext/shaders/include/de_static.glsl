#version 330

// Meshes in persistent buffers (GpuDraw): the values that are the same for a whole draw come in vanilla's
// DynamicTransforms block instead of the vertices. TextureMat = mesh to camera-relative transform (affine), with the three
// effect parameters in its unused bottom row; ColorModulator = the colour that is the vertex colour on the CPU path.
// Import minecraft:dynamictransforms.glsl first.
vec3 deStaticPosition(vec3 position) {
    return (TextureMat * vec4(position, 1.0)).xyz;
}

// Unit normal, cut to 8 bits per axis like the vertex format of the CPU path, so both paths shade alike.
vec3 deStaticNormal(vec3 normal) {
    return trunc(normalize(mat3(TextureMat) * normal) * 127.0) / 127.0;
}

vec3 deStaticParams() {
    return vec3(TextureMat[0][3], TextureMat[1][3], TextureMat[2][3]);
}
