#version 330

#moj_import <draconicnext:de_noise.glsl>
#moj_import <draconicnext:de_fog.glsl>

// Draconic Next detonation shock front (docs/next/visuals.md): a thin blue-white ring racing outward. Drawn on a
// flattened sphere whose equator (texCoord0.y = 0.5) is the ring; texCoord0.x runs around (seamless at 0/1).
// params.x = time in units of 10 ticks, seamless on a 100 unit wrap. params.y = scale (0..3 over the wave's life,
// widening the ring). params.z = alpha.
in vec2 texCoord0;
in vec3 params;

out vec4 fragColor;

void main() {
    float time = params.x;
    float scale = max(params.y, 0.0);
    float fade = clamp(params.z, 0.0, 1.0);
    float around = texCoord0.x;
    float off = texCoord0.y - 0.5;

    float width = 0.06 + 0.05 * scale;
    float ring = exp(-(off / width) * (off / width));

    // Break-up: 24 lattice cells around; noise z drifts 0.4 per unit (40 per wrap, period 8).
    float tear = 0.5 + 0.5 * deFbm(vec3(around * 24.0, off * 8.0, time * 0.4), vec3(24.0, 64.0, 8.0), 4);
    float body = ring * (0.45 + 0.85 * tear);

    vec3 colour = mix(vec3(0.22, 0.5, 1.0), vec3(0.88, 0.96, 1.0), smoothstep(0.55, 1.0, ring * tear * 1.3));
    float alpha = clamp(body, 0.0, 1.0) * fade;
    if (alpha <= 0.004) {
        discard;
    }
    fragColor = deFogBlend(vec4(colour, alpha));
}
