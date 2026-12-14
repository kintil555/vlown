// Toon water and shore foam. Needs minecraft:globals.glsl.
float vlownBayer2(vec2 p) {
    p = floor(p);
    return fract(p.x * 0.5 + p.y * p.y * 0.75);
}

// 4x4 Bayer threshold in (0, 1).
float vlownBayer4(vec2 p) {
    return vlownBayer2(p * 0.5) * 0.25 + vlownBayer2(p) + 0.03125;
}

float vlownNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec4 h = fract(sin(vec4(
        dot(i, vec2(127.1, 311.7)),
        dot(i + vec2(1.0, 0.0), vec2(127.1, 311.7)),
        dot(i + vec2(0.0, 1.0), vec2(127.1, 311.7)),
        dot(i + vec2(1.0, 1.0), vec2(127.1, 311.7)))) * 43758.5453);
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y);
}

// Distance to the nearest solid block touching this face.
float vlownShoreDistance(vec2 p, uint mask) {
    float d = 10.0;
    if ((mask & 1u) != 0u) d = min(d, p.y);
    if ((mask & 2u) != 0u) d = min(d, 1.0 - p.y);
    if ((mask & 4u) != 0u) d = min(d, p.x);
    if ((mask & 8u) != 0u) d = min(d, 1.0 - p.x);
    if ((mask & 16u) != 0u) d = min(d, length(p));
    if ((mask & 32u) != 0u) d = min(d, length(p - vec2(1.0, 0.0)));
    if ((mask & 64u) != 0u) d = min(d, length(p - vec2(0.0, 1.0)));
    if ((mask & 128u) != 0u) d = min(d, length(p - vec2(1.0)));
    return d;
}

// Rounds a 0..1 value to a few steps, mixing neighbouring steps in a screen-space Bayer pattern.
float vlownDither(float value, float threshold) {
    const float STEPS = 8.0;
    return floor(clamp(value, 0.0, 1.0) * STEPS + threshold) / STEPS;
}

vec4 vlownWater(vec4 color, vec4 texel, vec3 tint, uint flags, uint data, vec2 faceLocal, vec2 worldPos, vec3 light) {
    uint type = flags & 3u;
    float time = GameTime * 1200.0;
    // The dither lives on the screen, so shapes on the water stay smooth and only their shading is dithered.
    float cell = float(((flags >> 2u) & 7u) + 1u);
    float threshold = vlownBayer4(gl_FragCoord.xy / cell);

    if (type == 2u) {
        float shade = vlownDither(dot(texel.rgb, vec3(0.299, 0.587, 0.114)), threshold);
        color.rgb = tint * (0.55 + 0.55 * shade);
        color.a = max(color.a, 0.74);
    }

    if ((flags & 128u) != 0u) {
        float wave = dot(worldPos, vec2(0.8, 0.6)) * 0.42 - time * 0.11 + vlownNoise(worldPos * 0.35) * 1.6;
        float tri = abs(fract(wave) - 0.5) * 2.0;
        color.rgb += light * 0.16 * vlownDither(smoothstep(0.6, 1.0, tri) * 0.8, threshold);
    }

    if (data != 0u) {
        float widths[4] = float[4](0.65, 0.85, 1.05, 1.25);
        float total = widths[(flags >> 5u) & 3u];
        // Three bands from the shore outward, widths in blocks: a wide one, half of that, then a hairline at 5% of the second.
        float w1 = total * 0.5;
        float w2 = w1 * 0.5;
        float w3 = w2 * 0.05;
        float e1 = w1;
        float e2 = w1 + w2;
        float e3 = e2 + w3;
        float d = vlownShoreDistance(faceLocal, data);
        // Two slow noise layers bend the outer edge like lapping water. They shift all bands together.
        d += (vlownNoise(worldPos * 1.7 + vec2(time * 0.30, time * 0.17)) - 0.5) * 0.10
                + (vlownNoise(worldPos * 4.0 - time * 0.45) - 0.5) * 0.04;
        float a1 = (1.0 - smoothstep(e1 - 0.03, e1, d)) * 0.80;
        float a2 = (1.0 - smoothstep(e2 - 0.03, e2, d)) * 0.52;
        float soft = vlownDither(max(a1, a2), threshold);
        // The outer hairline is a 1-bit dither on the same screen grid as everything else, so it reads as dots.
        float in3 = smoothstep(e2 - 0.004, e2, d) * (1.0 - smoothstep(e3 - 0.004, e3, d));
        float edge = step(threshold, in3 * 0.6);
        float foam = max(soft, edge);
        // Off-white, a little bluer in the middle band, brightest on the hairline; all follow the light level of the face.
        vec3 base = d < e1 ? vec3(0.90, 0.95, 0.97) : vec3(0.84, 0.93, 0.97);
        vec3 foamColor = mix(base, vec3(0.98, 1.0, 1.0), edge) * light * (0.82 + 0.18 * foam);
        color = mix(color, vec4(foamColor, 0.92), foam);
    }
    return color;
}
