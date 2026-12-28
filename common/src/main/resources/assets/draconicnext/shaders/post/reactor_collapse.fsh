#version 330
#extension GL_ARB_separate_shader_objects : require

#include <draconicnext:de_noise.glsl>

// Draconic Next reactor stellar collapse, screen pass (docs/next/explosion.md "Stellar collapse"; ReactorCollapsePass).
// Redraws the level image (SceneSampler, a copy of the main colour) through four effects:
//  * Lens: around a collapsing core the space behind it bends. The background just outside the rim is magnified outward
//    (a radial squeeze toward the rim that fades within a few core radii and never samples inside the core disc), with a
//    heat shimmer close in. Only what lies behind the core moves (level depth against the core's distance), so the core
//    and anything in front of it stay put. A detonation sends one refraction ring out with the leading shock wave.
//  * Sky glitch: on sky pixels (the level depth is still clear there) horizontal bands slip sideways, split into colour
//    channels and posterize; a few times a second the bands reshuffle (slowly when gentle).
//  * The core's light on the sky: a bright point with a halo and a smear along the horizon, then the afterglow.
//  * Detonation: the sky washes white (the rest of the image a little), then the supernova shell rolls across the sky
//    from the core's direction.
// Info.x = clock in seconds, seamless on a 100 s wrap.
uniform sampler2D SceneSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform CollapseInfo {
    mat4 InvViewProj;   // clip space -> camera-relative world
    vec4 CoreScreen;    // xy core centre (NDC), z core radius on screen (NDC y units, x scaled by aspect), w core distance
    vec4 Lens;          // x lens strength, y shimmer, z shock ring radius on screen, w shock ring strength
    vec4 SkyA;          // x tint, y glitch, z flash, w afterglow
    vec4 SkyB;          // xyz unit direction of the core on the sky, w point brightness
    vec4 Light;         // rgb core light, w supernova shell progress (0 = none)
    vec4 Info;          // x clock, y aspect (width / height), z 1 = gentle (no jolts), w 1 = NDC depth runs 0..1
    vec4 Extra;         // x core radius (blocks), y sky weight
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

vec3 worldAt(vec2 ndc, float ndcDepth) {
    vec4 p = InvViewProj * vec4(ndc, ndcDepth, 1.0);
    return p.xyz / p.w;
}

float hash12(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 ndc = texCoord * 2.0 - 1.0;
    float aspect = Info.y;
    float time = Info.x;
    bool gentle = Info.z > 0.5;
    vec2 toAspect = vec2(aspect, 1.0);

    float depth = texture(DepthSampler, texCoord).r;
    // Reversed depth: the level clears to 0 (infinitely far), so untouched pixels are sky.
    bool sky = depth <= 0.0;
    float ndcDepth = Info.w > 0.5 ? depth : depth * 2.0 - 1.0;
    float dist = sky ? 1.0e9 : length(worldAt(ndc, ndcDepth));
    vec3 ray = normalize(worldAt(ndc, 0.5));

    // ---- Lens: work in polar coordinates around the core's screen position.
    vec2 d = (ndc - CoreScreen.xy) * toAspect;
    float r = length(d);
    vec2 dir = r > 1.0e-5 ? d / r : vec2(1.0, 0.0);
    float sampleR = r;
    vec2 shimmer = vec2(0.0);
    float rc = CoreScreen.z;
    if (Lens.x > 0.0 && rc > 0.0) {
        float radius = max(Extra.x, 0.25);
        float behind = smoothstep(CoreScreen.w - radius, CoreScreen.w + radius * 2.0, dist);
        float rim = rc * 1.02;
        float reach = 1.0 - smoothstep(rc * 3.0, rc * 7.0, r);
        float squeeze = Lens.x * 0.45 * exp(-max(r - rc, 0.0) / (rc * 1.2));
        if (r > rim) sampleR = mix(r, rim + (r - rim) * (1.0 - squeeze), reach * behind);
        // Heat shimmer close to the rim; the noise runs on the core's own scale so it shrinks with distance.
        float haze = Lens.y * behind * (1.0 - smoothstep(rc * 1.2, rc * 4.0, r)) * smoothstep(rc * 0.9, rc * 1.05, r);
        if (haze > 0.0) {
            vec3 p = vec3(d / rc * 2.5, time * 1.5);
            vec3 period = vec3(64.0, 64.0, 150.0);
            shimmer = vec2(deFastNoise(p, period, 3u), deFastNoise(p + vec3(17.0, 9.0, 0.0), period, 7u)) * haze * (0.04 * rc + 0.002);
        }
    }
    if (Lens.w > 0.0 && Lens.z > 0.0) {
        // Shock ring: a push-pull band (derivative of a bell) riding the leading wave.
        float x = (r - Lens.z) / (0.04 + Lens.z * 0.08);
        sampleR += x * exp(-x * x) * Lens.w * 0.04;
    }
    vec2 sampleNdc = CoreScreen.xy + dir * sampleR / toAspect + shimmer / toAspect;
    if (Lens.x <= 0.0 && Lens.w <= 0.0) sampleNdc = ndc;
    vec2 uv = clamp(sampleNdc * 0.5 + 0.5, vec2(0.0), vec2(1.0));
    vec4 scene = texture(SceneSampler, uv);
    vec3 colour = scene.rgb;

    // ---- Sky glitch (kept off the core's own surroundings, which the lens already works on).
    float glitch = SkyA.y * (rc > 0.0 ? smoothstep(rc * 2.5, rc * 7.0, r) : 1.0);
    if (sky && glitch > 0.0) {
        float rate = gentle ? 1.5 : 6.0;
        float beat = floor(time * rate);
        float bands = mix(10.0, 34.0, hash12(vec2(beat, 3.1)));
        float band = floor(texCoord.y * bands);
        float on = step(1.0 - glitch * 0.35, hash12(vec2(band, beat)));
        float slide = (hash12(vec2(band, beat + 7.0)) - 0.5) * 0.05 * glitch * on * (gentle ? 0.3 : 1.0);
        float split = (0.001 + 0.004 * glitch) * (0.4 + on);
        vec2 slid = uv + vec2(slide, 0.0);
        // Only sky slides into sky: a band never drags terrain or the core's glow along.
        if (max(texture(DepthSampler, slid + vec2(split, 0.0)).r, texture(DepthSampler, slid - vec2(split, 0.0)).r) > 0.0) {
            slid = uv;
            split = 0.0;
        }
        colour = vec3(texture(SceneSampler, slid + vec2(split, 0.0)).r, texture(SceneSampler, slid).g,
                texture(SceneSampler, slid - vec2(split, 0.0)).b);
        float levels = mix(28.0, 8.0, glitch);
        colour = mix(colour, floor(colour * levels + 0.5) / levels, on * glitch * 0.6);
        colour += Light.rgb * 0.04 * on * glitch;
        colour *= 1.0 - 0.05 * glitch * (0.5 + 0.5 * sin(texCoord.y * 1400.0));
    }

    // ---- The core's light on the sky.
    float angle = acos(clamp(dot(ray, SkyB.xyz), -1.0, 1.0));
    if (sky) {
        float elevation = asin(clamp(ray.y, -1.0, 1.0)) - asin(clamp(SkyB.y, -1.0, 1.0));
        float smear = exp(-elevation * elevation / 0.004 - angle * angle / 0.12);
        float point = exp(-angle * angle / 0.0004) * 3.0 + exp(-angle / 0.12) * 0.5 + smear * 0.6;
        colour += Light.rgb * point * SkyB.w;
        colour += Light.rgb * SkyA.w * (exp(-angle / 0.7) * 0.8 + 0.15);
    }

    // ---- Detonation: white-out, then the supernova shell.
    colour = mix(colour, vec3(1.0), clamp(SkyA.z, 0.0, 1.0) * (sky ? 1.0 : 0.35));
    if (Light.w > 0.0) {
        float s = Light.w;
        // Starts as a ring 0.3 rad out (never a small disc at the core's point) and fades in over its first second.
        float front = 0.3 + s * 2.5;
        float x = (angle - front) / (0.03 + 0.12 * s);
        float shell = (exp(-x * x) * pow(1.0 - s, 1.5) * 0.85 + (1.0 - smoothstep(0.0, front, angle)) * 0.18 * (1.0 - s)) * smoothstep(0.0, 0.13, s);
        vec3 shellColour = mix(vec3(0.85, 0.93, 1.0), vec3(1.0, 0.76, 0.5), s);
        // Sky only: across terrain its front is a great circle, a dead straight line over the ground.
        if (sky) colour += shellColour * shell * Extra.y;
    }

    fragColor = vec4(colour, scene.a);
}
