#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next crystal link (docs/next/visuals.md): the slim beam between a guardian crystal and the Chaos Crystal (ward
// recharge, fracture flicker) or the summoning point. A camera-facing ribbon (CrystalLinkShaders): texCoord0.x = across
// (0..1), texCoord0.y = blocks from the source end; energy runs toward larger y. params.x = time in seconds (wrapped on
// 120 s), params.y = length in blocks, params.z = power 0..1. vertexColor.rgb = tint, vertexColor.a = brightness.
// Look: a crisp violet filament inside a faint rippling sheath, with small sparks running along it. Output is
// premultiplied (emission in rgb, coverage in alpha).
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;

#include <draconicnext:de_output.glsl>

// Sparks sit in slots SPACING blocks apart that slide along at SPEED blocks per second: 6 * 120 / 2.5 = 288 slots per
// clock wrap, so slot ids taken mod SLOTS line up again when the clock wraps.
const float SPACING = 2.5;
const float SPEED = 6.0;
const float SLOTS = 288.0;
// Frequencies below are whole cycles per 120 s wrap.
const float WRAP = 1.0 / 120.0;

// One spark slot: a bright head with a short tail behind it, slightly off the filament. s = position in slot space
// (blocks, moving with the sparks), x = across the ribbon (-1..1), density = share of slots carrying a spark.
float spark(float slot, float s, float x, float density) {
    float id = mod(slot, SLOTS);
    if (deHash(vec2(id, 0.0), 0x2C1B3C6Du) > density) {
        return 0.0;
    }
    float head = (slot + 0.15 + 0.6 * deHash(vec2(id, 1.0), 0x297A2D39u)) * SPACING;
    float d = s - head;
    float trail = d > 0.0 ? exp(-d * d * 220.0) : exp(d * 2.2) * 0.75 + exp(-d * d * 220.0) * 0.25;
    float offset = (deHash(vec2(id, 2.0), 0x6A09E667u) - 0.5) * 0.35;
    float dx = x - offset;
    float body = exp(-dx * dx * 40.0);
    float halo = exp(-dx * dx * 5.0) * 0.35;
    return trail * (body + halo) * (0.7 + 0.6 * deHash(vec2(id, 3.0), 0xBB67AE85u));
}

void main() {
    float time = params.x;
    float len = max(params.y, 0.01);
    float power = clamp(params.z, 0.0, 1.0);
    float x = texCoord0.x * 2.0 - 1.0;
    float along = texCoord0.y;

    // Ends ease in and out so the link starts inside the crystal cores without a cut.
    float ends = smoothstep(0.0, 0.8, along) * smoothstep(0.0, 0.8, len - along);

    // Filament: about a tenth of the ribbon, never thinner than ~1.5 px on screen, with a quick shimmer.
    float width = max(0.07, fwidth(x) * 1.5);
    float filament = exp(-(x * x) / (width * width));
    float shimmer = 0.85 + 0.15 * sin(DE_TAU * (along * 0.8 - time * 240.0 * WRAP));

    // Sheath: a soft glow around the filament, rippling slowly toward the sink.
    float ripple = 0.7 + 0.3 * sin(DE_TAU * (along / 3.0 - time * 60.0 * WRAP));
    float sheath = exp(-x * x * 3.2) * ripple;

    // Sparks: the slot under this pixel and the one ahead (whose tail can reach back into this one).
    float s = along - time * SPEED;
    float slot = floor(s / SPACING);
    float density = mix(0.25, 0.7, power);
    float sparks = spark(slot, s, x, density) + spark(slot + 1.0, s, x, density);

    // A small flare where the link meets the sink.
    float sink = exp(-(len - along) * 1.6) * exp(-x * x * 4.0);

    vec3 tint = vertexColor.rgb;
    vec3 core = mix(tint, vec3(1.0), 0.35);
    vec3 sparkColour = mix(tint, vec3(1.0, 0.82, 0.96), 0.8);
    vec3 emission = core * filament * shimmer * 0.95 + tint * sheath * 0.28 + sparkColour * sparks * 2.6 + core * sink * 0.5;
    float strength = ends * vertexColor.a * (0.45 + 0.55 * power);
    // Premultiplied: a little coverage under the filament keeps it violet against a bright sky instead of washing out.
    float coverage = clamp(filament * 0.6 + sheath * 0.1 + sparks * 0.3, 0.0, 1.0);
    deOutput(deFogPremultiplied(vec4(emission, coverage) * strength));
}
