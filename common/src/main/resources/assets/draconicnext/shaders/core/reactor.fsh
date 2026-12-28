#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next reactor core (docs/next/visuals.md, section 4): a stormy plasma star. Storm fronts churn through a
// four-dimensional noise field sampled on the sphere itself (no UV poles or seams), warped by slower currents; bright
// filaments trace the folds, dark lanes open between cells, and rust-coloured specks drift in the cooler patches.
// texCoord0 = sphere UV (u around, v pole to pole). params.x = time in seconds, seamless on a 100 s wrap.
// params.y = core heat in thousands of degrees C (<= 0 a dormant core). params.z = unrest 0..1 (stress, collapse).
// Facing: the view space normal on world pipelines (DE_NORMAL), vertex red in the GUI (written by guiSphere).
// Collapse (world only): 1 - vertex green, 0..1 over the stellar collapse; the plasma climbs from the critical red through
// blue-white to white-hot, churns faster and its limb stops darkening (docs/next/explosion.md "Stellar collapse").
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;
#ifdef DE_NORMAL
layout(location = 4) in vec3 viewNormal;
#endif

#include <draconicnext:de_output.glsl>

float facing() {
#ifdef DE_NORMAL
    return clamp(abs(dot(normalize(viewNormal), normalize(-viewPosition))), 0.0, 1.0);
#else
    return clamp(vertexColor.r, 0.0, 1.0);
#endif
}

// Four-stop palette: shadow, body, glow, peak.
vec3 palette(float v, vec3 shadow, vec3 body, vec3 glow, vec3 peak) {
    v = clamp(v, 0.0, 1.0);
    if (v < 0.4) return mix(shadow, body, v / 0.4);
    if (v < 0.75) return mix(body, glow, (v - 0.4) / 0.35);
    return mix(glow, peak, (v - 0.75) / 0.25);
}

void main() {
    float time = params.x;
    float heat = params.y;
    float unrest = clamp(params.z, 0.0, 1.0);
    float mu = facing();
#ifdef DE_NORMAL
    float collapse = clamp(1.0 - vertexColor.g, 0.0, 1.0);
#else
    float collapse = 0.0;
#endif

    // Point on the unit sphere from the mesh UV.
    float lon = texCoord0.x * DE_TAU;
    float lat = texCoord0.y * 3.14159265;
    vec3 s = vec3(cos(lon) * sin(lat), cos(lat), sin(lon) * sin(lat));

    // Heat bands (thousands of C): dormant below 0.1, waking to 1.5, blue running band, violet past 6.5, red past 8.5.
    float awake = smoothstep(0.05, 1.5, heat);
    float hot = smoothstep(6.0, 8.5, heat);
    float critical = max(smoothstep(8.5, 11.0, heat), unrest * unrest);

    // Time axis: 0.2 per s (20 per wrap); every time period below divides 20.
    float w = time * 0.2 + collapse * collapse * 4.0;
    vec4 period = vec4(64.0, 64.0, 64.0, 10.0);

    // Slow currents warp the storm field; a collapsing core churns harder.
    vec3 p = s * 2.0;
    vec3 warp = vec3(deFbm4(vec4(p, w), period, 2, 11u),
                     deFbm4(vec4(p + vec3(5.2, 1.3, 2.8), w), period, 2, 23u),
                     deFbm4(vec4(p + vec3(9.7, 4.4, 7.1), w), period, 2, 37u));
    vec3 q = p + warp * (0.85 + 0.6 * max(unrest, collapse));

    // Billowing storm clouds, fine granulation, and flares where the clouds are densest.
    float clouds = deFbm4(vec4(q * 1.5, w * 2.0), period, 4, 51u);
    float granules = deNoise4(vec4(s * 13.0 + warp, w * 3.0), period, 61u);
    float folds = max(0.0, 1.0 - abs(deFbm4(vec4(q * 2.4, w * 2.0), period, 2, 67u)));
    float flares = pow(folds, 6.0) * smoothstep(-0.05, 0.35, clouds);
    // Large dark patches that drift slowly.
    float patches = smoothstep(0.0, 0.45, deFbm4(vec4(s * 1.2 + warp * 0.3, w), period, 2, 79u));
    // Fine rust specks in the darker matter.
    float specks = smoothstep(0.25, 0.65, deNoise4(vec4(q * 7.0, w * 2.0), period, 97u));

    // A hotter core runs a little brighter within the blue band.
    float v = clamp(0.47 + 0.08 * smoothstep(1.5, 6.5, heat) + 0.95 * clouds + 0.07 * granules + 0.35 * flares - 0.32 * patches, 0.0, 1.0);

    vec3 colour;
    if (heat <= 0.0) {
        // Dormant core: a dark slate crust with faint cold light in its lanes.
        colour = palette(v, vec3(0.012, 0.016, 0.03), vec3(0.03, 0.045, 0.08), vec3(0.08, 0.14, 0.24), vec3(0.22, 0.36, 0.52));
    } else {
        vec3 blue = palette(v, vec3(0.008, 0.022, 0.13), vec3(0.035, 0.17, 0.64), vec3(0.18, 0.6, 1.0), vec3(0.85, 0.96, 1.0));
        vec3 violet = palette(v, vec3(0.1, 0.03, 0.24), vec3(0.42, 0.28, 0.92), vec3(0.78, 0.7, 1.0), vec3(1.0, 0.98, 1.0));
        vec3 red = palette(v, vec3(0.2, 0.012, 0.0), vec3(0.82, 0.16, 0.02), vec3(1.0, 0.56, 0.12), vec3(1.0, 0.93, 0.72));
        vec3 dormant = palette(v, vec3(0.012, 0.016, 0.03), vec3(0.03, 0.045, 0.08), vec3(0.08, 0.14, 0.24), vec3(0.22, 0.36, 0.52));
        colour = mix(mix(blue, violet, hot), red, critical);
        // Rust specks sit in the darker matter; on a red core they read as soot.
        vec3 speck = mix(vec3(0.62, 0.32, 0.1), vec3(0.08, 0.01, 0.0), critical);
        colour = mix(colour, speck, specks * (1.0 - smoothstep(0.25, 0.55, v)) * 0.6);
        colour = mix(dormant, colour, awake);
        // A collapsing core flickers.
        if (unrest > 0.0) {
            colour *= 1.0 + 0.25 * unrest * deFbm4(vec4(s * 0.8, w * 6.0), period, 2, 113u);
        }
    }

    // Stellar collapse (20 s): the palette climbs like a heating star, red through yellow-white (about 10 s in) to
    // blue-white (about 15 s in), then white-hot over the last two and a half seconds, and the whole star brightens.
    if (collapse > 0.0) {
        vec3 yellow = palette(v, vec3(0.42, 0.16, 0.03), vec3(1.0, 0.62, 0.22), vec3(1.0, 0.9, 0.62), vec3(1.0, 0.98, 0.9));
        vec3 blueWhite = palette(v, vec3(0.16, 0.24, 0.7), vec3(0.5, 0.68, 1.0), vec3(0.86, 0.93, 1.0), vec3(1.0));
        colour = mix(colour, yellow, smoothstep(0.0, 0.5, collapse));
        colour = mix(colour, blueWhite, smoothstep(0.5, 0.75, collapse));
        colour = mix(colour, vec3(1.0, 0.98, 0.95), smoothstep(0.88, 1.0, collapse) * 0.45);
        colour *= 1.0 + 0.45 * collapse;
    }

    // Limb: the disc darkens and deepens toward its edge, so it reads as a ball rather than a flat disc (less so as it
    // collapses: a white-hot star is bright to its rim).
    float limb = 0.55 + 0.45 * sqrt(mu);
    colour *= mix(limb, 0.85 + 0.15 * sqrt(mu), collapse);
    deOutput(deFogBlend(vec4(colour, 1.0)));
}
