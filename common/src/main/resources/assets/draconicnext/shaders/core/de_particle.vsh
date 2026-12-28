#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

// Shader particles (docs/next/visuals.md, section 10) on the vanilla particle vertex format. ShaderParticle packs:
//   UV0   = (+-(1 + clock), +-(1 + seed + life)): the signs mark the quad corner, clock is the particle's own age in
//           seconds, seed an integer 0..255, life the fraction of the lifetime 0..1.
//   Color = tint (rgb multiplies the palette) and fade (alpha).
//   UV2   = (kind | block light << 4 | sky light << 8, heat 0..255 | glow 0..127 << 8).
layout(location = 0) in vec3 Position;
layout(location = 2) in vec2 UV0;
layout(location = 1) in vec4 Color;
layout(location = 4) in ivec2 UV2;

uniform sampler2D Sampler2;

layout(location = 0) out vec2 local;
layout(location = 1) out vec4 tint;
// (clock, seed, life, kind)
layout(location = 2) out vec4 data;
// (heat 0..1, glow 0..1)
layout(location = 3) out vec2 heatGlow;
// World light at the particle (the lightmap colour), for the smoke.
layout(location = 4) out vec3 lightColour;
// Camera-relative position, for de_fog.glsl.
layout(location = 7) out vec3 fogPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    fogPosition = Position;
    local = sign(UV0);
    vec2 encoded = abs(UV0) - 1.0;
    float seed = floor(encoded.y);
    data = vec4(encoded.x, seed, encoded.y - seed, float(UV2.x & 15));
    heatGlow = vec2(float(UV2.y & 255) / 255.0, float((UV2.y >> 8) & 127) / 127.0);
    lightColour = sample_lightmap(Sampler2, ivec2((UV2.x >> 4) & 15, (UV2.x >> 8) & 15) * 16).rgb;
    tint = Color;
}
