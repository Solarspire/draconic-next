#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Shared vertex stage of the DE effect shaders. Per-draw parameters travel as vertex attributes: UV1 and UV2 are
// declared as 32 bit floats by DEShaders.FX/FX3 (written through setOverlay/setLight as raw float bits) and LineWidth
// carries a third float in the FX3 formats (DE_PARAM2). Formats with a Normal (DE_NORMAL) also forward the view space
// normal, for silhouette and limb terms.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in float UV1;
in float UV2;
#ifdef DE_PARAM2
in float LineWidth;
#endif
#ifdef DE_NORMAL
in vec3 Normal;
#endif

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 params;
// View space position (parallax in energy_crystal, view direction for the silhouette terms).
out vec3 viewPosition;
// Camera-relative position, for de_fog.glsl (the same input vanilla feeds its fog distance functions).
out vec3 fogPosition;
#ifdef DE_NORMAL
out vec3 viewNormal;
#endif

void main() {
    vec3 position = Position;
#if defined(DE_INFLATE) && defined(DE_NORMAL)
    // Overlay shells (the guardian shield) are pushed DE_INFLATE blocks out along the model normal, so the shell lies
    // just outside the model surface and wins a GREATER_THAN_OR_EQUAL depth test against it from every angle. An EQUAL
    // test cannot be trusted across two shader programs: nothing makes them round depth identically.
    float normalLength = length(Normal);
    if (normalLength > 1.0e-4) {
        position += Normal * (DE_INFLATE / normalLength);
    }
#endif
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    viewPosition = (ModelViewMat * vec4(position, 1.0)).xyz;
    fogPosition = position;
    vertexColor = Color;
    texCoord0 = UV0;
#ifdef DE_PARAM2
    params = vec3(UV1, UV2, LineWidth);
#else
    params = vec3(UV1, UV2, 0.0);
#endif
#ifdef DE_NORMAL
    viewNormal = mat3(ModelViewMat) * Normal;
#endif
}
