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
    const float STEPS = 5.0;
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
        float d = vlownShoreDistance(faceLocal, data) / widths[(flags >> 5u) & 3u];
        d += (vlownNoise(worldPos * 2.5 + time * 0.35) - 0.5) * 0.10;
        // Soft white at the shore, fading to transparent outwards.
        float fade = 1.0 - smoothstep(0.04, 0.68, d);
        float foam = fade * fade * 0.55 + fade * 0.25;
        // One faint ripple drifting away from the shore.
        float drift = fract(time * 0.22);
        float ripple = 1.0 - smoothstep(0.0, 0.07, abs(d - mix(0.12, 0.62, drift)));
        foam = max(foam, ripple * (1.0 - drift) * 0.45);
        vec3 foamColor = vec3(0.90, 0.95, 0.96) * light;
        color = mix(color, vec4(foamColor, 0.92), vlownDither(foam, threshold));
    }
    return color;
}
