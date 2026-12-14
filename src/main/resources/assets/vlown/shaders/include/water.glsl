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

vec4 vlownWater(vec4 color, vec4 texel, vec3 tint, uint flags, uint data, vec2 faceLocal, vec2 worldPos, vec3 light) {
    uint type = flags & 3u;
    float size = float(((flags >> 2u) & 7u) + 1u);
    float cells = 32.0 / size;
    float time = GameTime * 1200.0;
    // Snap to the dither grid so every effect is crisp pixel art.
    vec2 world = (floor(worldPos * cells) + 0.5) / cells;
    vec2 local = clamp(faceLocal + (world - worldPos), 0.0, 1.0);
    float threshold = vlownBayer4(worldPos * cells);

    if (type == 2u) {
        float shade = floor(dot(texel.rgb, vec3(0.299, 0.587, 0.114)) * 4.0 + threshold) / 4.0;
        color.rgb = tint * (0.55 + 0.55 * shade);
        color.a = max(color.a, 0.74);
    }

    if ((flags & 128u) != 0u) {
        float wave = dot(world, vec2(0.8, 0.6)) * 0.42 - time * 0.11 + vlownNoise(world * 0.35) * 1.6;
        float tri = abs(fract(wave) - 0.5) * 2.0;
        float band = smoothstep(0.6, 1.0, tri) * 0.8;
        color.rgb += light * 0.16 * step(threshold, band);
    }

    if (data != 0u) {
        float widths[4] = float[4](0.65, 0.85, 1.05, 1.25);
        float d = vlownShoreDistance(local, data) / widths[(flags >> 5u) & 3u];
        d += (vlownNoise(world * 3.0 + time * 0.45) - 0.5) * 0.06;
        float foam = step(d, 0.13);
        // Inner rings: thinner, with longer dashes, the further from the shore.
        vec3 centers = vec3(0.25, 0.42, 0.60);
        vec3 halves = vec3(0.045, 0.030, 0.018);
        vec3 frequencies = vec3(5.0, 3.0, 1.7);
        vec3 cuts = vec3(0.42, 0.46, 0.50);
        vec3 strengths = vec3(0.92, 0.78, 0.62);
        for (int k = 0; k < 3; k++) {
            float center = centers[k] + sin(time * 1.4 - float(k) * 1.2) * 0.018;
            float dash = vlownNoise(world * frequencies[k] + vec2(time * 0.18, -time * 0.13) * float(k + 1));
            if (abs(d - center) < halves[k] && dash > cuts[k]) {
                foam = max(foam, step(threshold, strengths[k]));
            }
        }
        vec3 foamColor = vec3(0.88, 0.94, 0.95) * light;
        color = mix(color, vec4(foamColor, 0.94), foam);
    }
    return color;
}
