#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// The two sparkle rings of an energy crystal from one persistent buffer (CrystalRing.java), the same sprites as
// CrystalRenderer.submitRing: a wavy outer ring and a tilted inner ring turning the other way. Draws with de_glow.fsh.
// Position.x = sprite number, Position.y = 0 outer, 1 inner; UV0 = sprite corner (-1 or 1 on each axis).
// ModelOffset = block origin relative to the camera, ColorModulator = outer colour.
// TextureMat[0] = angles that move with time: outer turn, outer wave, outer size wave, inner turn.
// TextureMat[1] = camera right, w = sprites per ring. TextureMat[2] = camera up, w = distance fade (larger sprites).
// TextureMat[3].x = sprite sheet column of the outer sprites / 8, y = 1 for the red inner ring (wireless), 0 for cyan.
in vec3 Position;
in vec2 UV0;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 fogPosition;

const float TAU = 6.28318530718;

void main() {
    float slot = Position.x / TextureMat[1].w * TAU;
    float fade = TextureMat[2].w;
    vec3 centre;
    vec2 cell;
    float size;
    if (Position.y < 0.5) {
        float angle = slot + TextureMat[0].x;
        centre = vec3(sin(angle) * 0.42, sin(slot * 3.0 + TextureMat[0].y) * 0.06, cos(angle) * 0.42);
        size = 0.025 + 0.02 * (0.5 + 0.5 * sin(slot * 5.0 + TextureMat[0].z)) + fade * 0.12;
        cell = vec2(TextureMat[3].x, 0.125);
        vertexColor = ColorModulator;
    } else {
        float angle = slot - TextureMat[0].w;
        float x = sin(angle) * 0.3, z = cos(angle) * 0.3;
        centre = vec3(x, z * 0.35, z * 0.94);
        size = 0.015 + fade * 0.04;
        cell = vec2(0.0);
        vertexColor = TextureMat[3].y > 0.5 ? vec4(1.0, 48.0 / 255.0, 32.0 / 255.0, 1.0) : vec4(64.0 / 255.0, 224.0 / 255.0, 1.0, 1.0);
    }
    vec3 position = ModelOffset + 0.5 + centre + (TextureMat[1].xyz * UV0.x + TextureMat[2].xyz * UV0.y) * size;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    fogPosition = position;
    texCoord0 = cell + vec2(UV0.x > 0.0 ? 0.125 : 0.0, UV0.y > 0.0 ? 0.0 : 0.125);
}
