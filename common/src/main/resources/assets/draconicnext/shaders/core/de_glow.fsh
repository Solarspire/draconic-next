#version 330

#moj_import <draconicnext:de_fog.glsl>

// Additive glow (docs/next/visuals.md, section 9): texture x vertex colour, blended SRC_ALPHA, ONE, so a dark tint adds
// a little light instead of darkening what lies behind it. Emission fades into fog like vanilla lightning.
uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 colour = texture(Sampler0, texCoord0) * vertexColor;
    if (colour.a < 0.004) {
        discard;
    }
    fragColor = deFogFade(colour);
}
