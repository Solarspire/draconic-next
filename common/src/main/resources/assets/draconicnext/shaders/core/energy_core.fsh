#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>
#include <draconicnext:de_fog.glsl>

// Draconic Next energy core (docs/next/energy-core.md section 8): a geodesic crystal whose triangular facets are cut
// in the shader from an icosahedron subdivided by tier. Charge waves sweep across the facets, energy runs along the
// facet seams, the centre glows hot and the colour runs violet -> rose -> amber with the fill (tier 8 ends white-gold).
// DE_CORE_SHELL builds the additive outer shell instead: a fresnel rim and a fine counter-rotating lattice.
//
// texCoord0 = sphere coordinates of the rotating mesh (u around, v pole to pole). params.x = clock in seconds, seamless
// on a 240 s wrap (every animated term below repeats a whole number of times per wrap). params.y = fill 0..1.
// params.z = tier 1..8, negative when the core has a custom colour (picked in the core screen), which then comes in
// vertexColor.rgb. vertexColor.a = forming intensity 0..1.
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 params;
layout(location = 3) in vec3 viewPosition;
layout(location = 4) in vec3 viewNormal;

#include <draconicnext:de_output.glsl>

const float PI = 3.14159265359;
const float PHI = 1.61803398875;
const vec3 ICO[12] = vec3[12](
        vec3(-1.0, PHI, 0.0), vec3(1.0, PHI, 0.0), vec3(-1.0, -PHI, 0.0), vec3(1.0, -PHI, 0.0),
        vec3(0.0, -1.0, PHI), vec3(0.0, 1.0, PHI), vec3(0.0, -1.0, -PHI), vec3(0.0, 1.0, -PHI),
        vec3(PHI, 0.0, -1.0), vec3(PHI, 0.0, 1.0), vec3(-PHI, 0.0, -1.0), vec3(-PHI, 0.0, 1.0));
const ivec3 FACES[20] = ivec3[20](
        ivec3(0, 11, 5), ivec3(0, 5, 1), ivec3(0, 1, 7), ivec3(0, 7, 10), ivec3(0, 10, 11),
        ivec3(1, 5, 9), ivec3(5, 11, 4), ivec3(11, 10, 2), ivec3(10, 7, 6), ivec3(7, 1, 8),
        ivec3(3, 9, 4), ivec3(3, 4, 2), ivec3(3, 2, 6), ivec3(3, 6, 8), ivec3(3, 8, 9),
        ivec3(4, 9, 5), ivec3(2, 4, 11), ivec3(6, 2, 10), ivec3(8, 6, 7), ivec3(9, 8, 1));

// One triangle of the geodesic sphere: its centre direction, the distance to its nearest seam in sub-triangle
// barycentric units (0 on a seam, 1/3 in the middle) and a stable id hash.
struct Facet {
    vec3 centre;
    float seam;
    float id;
};

Facet geodesic(vec3 d, float frequency) {
    int face = 0;
    float best = -10.0;
    for (int i = 0; i < 20; i++) {
        float k = dot(d, ICO[FACES[i].x] + ICO[FACES[i].y] + ICO[FACES[i].z]);
        if (k > best) {
            best = k;
            face = i;
        }
    }
    vec3 a = normalize(ICO[FACES[face].x]), b = normalize(ICO[FACES[face].y]), c = normalize(ICO[FACES[face].z]);
    vec3 normal = normalize(a + b + c);
    // Gnomonic projection onto the face plane keeps every seam a great circle.
    vec3 p = d * (dot(a, normal) / dot(d, normal));
    vec3 e0 = b - a, e1 = c - a, e2 = p - a;
    float d00 = dot(e0, e0), d01 = dot(e0, e1), d11 = dot(e1, e1), d20 = dot(e2, e0), d21 = dot(e2, e1);
    float inv = 1.0 / (d00 * d11 - d01 * d01);
    float wb = (d11 * d20 - d01 * d21) * inv, wc = (d00 * d21 - d01 * d20) * inv;
    vec3 s = max(vec3(1.0 - wb - wc, wb, wc), 0.0) * frequency;
    vec3 cell = clamp(floor(s), 0.0, frequency - 1.0);
    vec3 f = s - cell;
    bool up = f.x + f.y + f.z < 1.5;
    Facet facet;
    facet.seam = up ? min(f.x, min(f.y, f.z)) : min(1.0 - f.x, min(1.0 - f.y, 1.0 - f.z));
    vec3 middle = (cell + vec3(up ? 1.0 / 3.0 : 2.0 / 3.0)) / frequency;
    facet.centre = normalize(a * middle.x + b * middle.y + c * middle.z);
    facet.id = deHash(vec3(float(face), cell.x * 2.0 + (up ? 1.0 : 0.0), cell.y), 0x5BD1E995u);
    return facet;
}

// Sphere direction of the rotating mesh from its sphere coordinates.
vec3 sphereDirection(vec2 uv) {
    float around = uv.x * DE_TAU, polar = uv.y * PI;
    return vec3(sin(polar) * cos(around), cos(polar), sin(polar) * sin(around));
}

// Charge colour: violet when empty, rose at half, amber when full; tier 8 burns toward white-gold at the top. A custom
// colour runs from a deep shade when empty to a bright, slightly whitened tone when full (EnergyCoreBeams.coreRgb).
vec3 chargeColour(float fill, bool top, bool custom, vec3 picked) {
    if (custom) {
        vec3 colour = mix(picked * 0.55, mix(picked, vec3(1.0), 0.2), fill);
        return top ? mix(colour, vec3(1.0, 0.92, 0.66), smoothstep(0.55, 1.0, fill) * 0.5) : colour;
    }
    vec3 colour = deRamp3(fill, vec3(0.45, 0.17, 1.0), vec3(0.95, 0.24, 0.62), vec3(1.0, 0.62, 0.16));
    return top ? mix(colour, vec3(1.0, 0.92, 0.66), smoothstep(0.55, 1.0, fill) * 0.7) : colour;
}

// Facets per icosahedron edge by tier: the triangles stay a similar size as the sphere grows.
float frequency(float tier) {
    return tier < 1.5 ? 1.0 : tier < 3.5 ? 2.0 : tier < 5.5 ? 3.0 : tier < 7.5 ? 4.0 : 5.0;
}

// Antialiased line on a seam distance.
float seamLine(float seam, float width) {
    float w = fwidth(seam);
    return 1.0 - smoothstep(width - w, width + w, seam);
}

void main() {
    float time = params.x;
    float fill = clamp(params.y, 0.0, 1.0);
    bool custom = params.z < 0.0;
    float tier = abs(params.z);
    bool top = tier > 7.5;
    float intensity = vertexColor.a;
    vec3 d = sphereDirection(texCoord0);
    vec3 view = normalize(-viewPosition);
    float facing = abs(dot(normalize(viewNormal), view));
    vec3 charge = chargeColour(fill, top, custom, vertexColor.rgb);

#ifdef DE_CORE_SHELL
    // Outer shell: a fresnel rim plus a faint lattice, a finer cut than the core so the two drift across each other.
    Facet lattice = geodesic(d, frequency(tier) + 1.0);
    float rim = pow(1.0 - facing, 3.0);
    // Lattice lines fade toward the limb, where they would crowd together.
    float line = seamLine(lattice.seam, 0.02) * facing;
    // Light runs around the lattice in slow bands (40 per wrap).
    float run = 0.5 + 0.5 * sin(DE_TAU * (dot(d, normalize(vec3(0.3, 1.0, -0.2))) * 2.0 - time / 6.0));
    vec3 tint = custom ? mix(vertexColor.rgb, vec3(1.0), 0.35) : top ? vec3(1.0, 0.74, 0.3) : vec3(0.3, 0.86, 1.0);
    tint = mix(tint, charge, 0.3);
    float glow = rim * (0.6 + 0.3 * fill) + line * (0.1 + 0.25 * run) * (0.5 + 0.5 * fill);
    glow *= intensity * (0.92 + 0.08 * sin(DE_TAU * time / 8.0));
    deOutput(deFogFade(vec4(mix(tint, vec3(1.0), rim * 0.3), clamp(glow, 0.0, 1.0))));
#else
    float activity = 0.25 + 0.75 * fill;
    Facet facet = geodesic(d, frequency(tier));

    // Crystal shading: an emissive light orbiting inside the core once a minute (4 per wrap) brightens facets that
    // face it, quantised per facet so the triangles read as cut faces.
    float orbit = DE_TAU * time / 60.0;
    vec3 light = normalize(vec3(cos(orbit), 0.45 * sin(orbit * 2.0), sin(orbit)));
    float shade = 0.5 + 0.5 * dot(facet.centre, light);
    // Each facet breathes on its own phase (period 4 s, 60 per wrap).
    float breathe = 0.5 + 0.5 * sin(DE_TAU * (time / 4.0 + facet.id));

    // Charge waves: three fronts, each starting from a random point and sweeping to the far side (periods 6, 8 and
    // 12 s). The source sequence repeats on the wrap.
    float wave = 0.0, seamWave = 0.0;
    for (int k = 0; k < 3; k++) {
        float period = k == 0 ? 6.0 : k == 1 ? 8.0 : 12.0;
        float phase = time / period + float(k) * 0.37;
        float cycle = mod(floor(phase), 240.0 / period);
        float local = fract(phase);
        vec3 source = deGradient(vec3(cycle, float(k), 7.0));
        float front = local * (PI + 0.8) - 0.4;
        float fade = (1.0 - local) * (1.0 - local);
        float atFacet = acos(clamp(dot(facet.centre, source), -1.0, 1.0)) - front;
        float atPixel = acos(clamp(dot(d, source), -1.0, 1.0)) - front;
        wave += exp(-atFacet * atFacet * 18.0) * fade;
        seamWave += exp(-atPixel * atPixel * 60.0) * fade;
    }
    wave *= activity;
    seamWave *= activity;

    // Energy streaming through the core (drifts along z at 0.25 per s, period 60 -> 4 per wrap).
    float flow = deFbm(d * 2.4 + vec3(0.0, 0.0, time * 0.25), vec3(64.0, 64.0, 60.0), 3);

    // Facet body: deep charge colour, lit per facet (the cut), glowing up toward its seams where energy leaks
    // through, with the flow showing beneath. A passing wave lights whole facets.
    float cut = 0.18 + 0.55 * shade * shade + 0.22 * (facet.id - 0.5) + 0.1 * breathe * activity;
    float leak = exp(-facet.seam * 16.0);
    float body = cut + 0.35 * leak * (0.6 + 0.4 * activity) + 0.7 * wave;
    vec3 colour = charge * body * (0.8 + 0.4 * flow);

    // Seams: thin white-hot lines, hotter where a wave front passes or where sparks run along them (bands, 120
    // per wrap).
    float sparks = pow(0.5 + 0.5 * sin(DE_TAU * (dot(d, normalize(vec3(1.0, 0.6, 0.3))) * 3.0 - time / 2.0) + 3.0 * flow), 6.0);
    float seam = seamLine(facet.seam, 0.02);
    float hot = 0.55 + 0.45 * activity + 1.3 * seamWave + 0.9 * sparks * activity;
    vec3 seamColour = mix(charge, vec3(1.0), 0.35 + 0.35 * fill);
    colour = mix(colour, seamColour * hot, clamp(seam, 0.0, 1.0));

    // Inner glow: brighter toward the middle of the disc, darker toward the limb (the shell supplies the rim).
    colour *= mix(0.5, 1.15, pow(facing, 0.8));
    colour += charge * pow(facing, 6.0) * (0.25 + 0.35 * fill);
    deOutput(deFogBlend(vec4(colour * (0.35 + 0.65 * intensity), 1.0)));
#endif
}
