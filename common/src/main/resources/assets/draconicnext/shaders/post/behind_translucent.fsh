#version 330
#extension GL_ARB_separate_shader_objects : require

// Opaque effects behind water or stained glass, laid over the finished image of a shader pack. The pack has already blended
// the water or glass, so some of it has to stay visible here. Where nothing is in front, the effects are drawn again at full strength.

uniform sampler2D EffectSampler;

layout(location = 0) out vec4 fragColor;

const float STRENGTH = 0.5;

void main() {
    vec4 effect = texelFetch(EffectSampler, ivec2(gl_FragCoord.xy), 0);
    if (effect.a == 0.0) discard;
    fragColor = vec4(effect.rgb, STRENGTH);
}
