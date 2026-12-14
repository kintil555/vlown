// Toon water, shore foam and swim waves. Needs minecraft:globals.glsl (VlownParams, VlownRipples).
float vlownBayer2(vec2 p) {
    p = floor(p);
    return fract(p.x * 0.5 + p.y * p.y * 0.75);
}

// 4x4 Bayer threshold in (0, 1).
float vlownBayer4(vec2 p) {
    return vlownBayer2(p * 0.5) * 0.25 + vlownBayer2(p) + 0.03125;
}

// Integer hash, so noise stays clean at any coordinate (no sin() precision artifacts).
uint vlownPcg(uint v) {
    uint s = v * 747796405u + 2891336453u;
    uint w = ((s >> ((s >> 28u) + 4u)) ^ s) * 277803737u;
    return (w >> 22u) ^ w;
}

float vlownHash(ivec2 p) {
    return float(vlownPcg(uint(p.x) + vlownPcg(uint(p.y)))) * (1.0 / 4294967295.0);
}

// Smooth value noise with a quintic fade.
float vlownNoise(vec2 p) {
    ivec2 i = ivec2(floor(p));
    vec2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = vlownHash(i);
    float b = vlownHash(i + ivec2(1, 0));
    float c = vlownHash(i + ivec2(0, 1));
    float d = vlownHash(i + ivec2(1, 1));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float vlownFbm(vec2 p) {
    return vlownNoise(p) * 0.65 + vlownNoise(p * 2.03 + vec2(11.7, 4.3)) * 0.35;
}

// Distance from a block corner to the nearest solid block, stored in 3 bits. 0 means 2 blocks or more.
float vlownCornerDistance(uint bits, uint corner) {
    uint s = (bits >> (3u * corner)) & 7u;
    return s == 0u ? 2.0 : float(7u - s) * 0.25;
}

// Shore distance over a face. The corner values are shared with the neighbouring faces, so the field is continuous.
float vlownShoreDistance(vec2 p, uint bits) {
    p = clamp(p, 0.0, 1.0);
    float d00 = vlownCornerDistance(bits, 0u);
    float d10 = vlownCornerDistance(bits, 1u);
    float d01 = vlownCornerDistance(bits, 2u);
    float d11 = vlownCornerDistance(bits, 3u);
    return mix(mix(d00, d10, p.x), mix(d01, d11, p.x), p.y);
}

// Rounds a 0..1 value to a few steps, mixing neighbouring steps in a screen-space Bayer pattern.
float vlownDither(float value, float threshold) {
    const float STEPS = 8.0;
    return floor(clamp(value, 0.0, 1.0) * STEPS + threshold) / STEPS;
}

float vlownBand(float d, float lo, float hi, float soft) {
    return smoothstep(lo - soft, lo, d) * (1.0 - smoothstep(hi - soft, hi, d));
}

// Positions are wrapped to 1024 blocks, so differences wrap as well.
vec2 vlownDelta(vec2 a, vec2 b) {
    vec2 d = a - b;
    return d - 1024.0 * floor(d / 1024.0 + 0.5);
}

// Swimmers, splashes and wakes from the Globals block. x = foam, y = wave highlight, both 0..1.
vec2 vlownSwim(vec2 p, float time) {
    float foam = 0.0;
    float wave = 0.0;
    for (int i = 0; i < 32; i++) {
        vec4 r = VlownRipples[i];
        if (r.w <= 0.0) {
            continue;
        }
        vec2 dl = vlownDelta(p, r.xy);
        float d2 = dot(dl, dl);
        if (i < 4) {
            // Foam collar around the body, with waves that keep moving outward.
            if (d2 > 10.0) {
                continue;
            }
            float d = sqrt(d2);
            vec2 dir = dl / max(d, 0.001);
            float radius = 0.5 + (vlownNoise(dir * 1.3 + vec2(time * 0.45, -time * 0.3)) - 0.5) * 0.14;
            float collar = 1.0 - smoothstep(0.05, 0.17, abs(d - radius));
            float gate = smoothstep(0.30, 0.52, vlownNoise(p * 6.0 + vec2(time * 0.9, -time * 0.6)) + 0.12);
            foam = max(foam, collar * gate * r.w);
            float reach = (1.0 - smoothstep(0.8, 3.0, d)) * smoothstep(0.35, 0.8, d);
            float crest = 0.5 + 0.5 * sin(d * 9.0 - time * 4.5 + (vlownNoise(p * 2.0) - 0.5) * 1.5);
            wave = max(wave, reach * smoothstep(0.55, 0.95, crest) * r.w);
        } else if (i < 10) {
            // Splash: rings leave the impact point, slowing down and fading.
            if (d2 > 25.0) {
                continue;
            }
            float d = sqrt(d2);
            float age = r.z;
            float fade = 1.0 - clamp(age / 1.8, 0.0, 1.0);
            float front = 0.3 + (1.0 - exp(-age * 2.4)) * (1.1 + 1.7 * r.w);
            float thick = 0.09 + 0.05 * age;
            for (int k = 0; k < 3; k++) {
                float rk = front * (1.0 - 0.27 * float(k));
                float band = 1.0 - smoothstep(0.0, thick * (1.0 + 0.3 * float(k)), abs(d - rk));
                float amp = k == 0 ? 1.0 : (k == 1 ? 0.7 : 0.45);
                wave = max(wave, band * amp * fade);
                if (k == 0) {
                    float gate = smoothstep(0.25, 0.5, vlownNoise(p * 5.0 + vec2(age * 2.0, 0.0)) + 0.2);
                    foam = max(foam, band * gate * fade);
                }
            }
            float burst = (1.0 - smoothstep(0.0, 0.35 + 0.5 * r.w, d)) * (1.0 - smoothstep(0.0, 0.6, age)) * r.w;
            foam = max(foam, burst * smoothstep(0.2, 0.45, vlownNoise(p * 7.0 + age * 3.0) + 0.2));
        } else {
            // Wake point: a patch of foam that widens as it ages, so the trail spreads slowly behind the swimmer.
            float age = r.z;
            float radius = 0.22 + age * 0.2;
            if (d2 > radius * radius) {
                continue;
            }
            float d = sqrt(d2);
            float v = (1.0 - smoothstep(radius * 0.45, radius, d)) * pow(1.0 - clamp(age / 2.0, 0.0, 1.0), 1.3);
            float gate = smoothstep(0.22, 0.5, vlownNoise(p * 7.0 + vec2(time * 0.5, age)) + v * 0.45);
            foam = max(foam, v * gate);
            wave = max(wave, v * 0.35);
        }
    }
    return vec2(foam, wave);
}

vec4 vlownWater(vec4 color, vec4 texel, vec3 tint, uint flags, uint data, vec2 faceLocal, vec2 worldPos, vec3 light) {
    uint type = flags & 3u;
    float time = VlownParams.z;
    // The dither lives on the screen, so shapes on the water stay smooth and only their shading is dithered.
    // Every dither below uses this same cell size.
    float cell = max(VlownParams.x, 1.0);
    float threshold = vlownBayer4(gl_FragCoord.xy / cell);

    if (type == 2u) {
        float shade = vlownDither(dot(texel.rgb, vec3(0.299, 0.587, 0.114)), threshold);
        color.rgb = tint * (0.55 + 0.55 * shade);
        color.a = max(color.a, 0.74);
    }

    // Four 3-bit corner distances: the data byte plus four bits of the type byte.
    uint corners = data | (((flags >> 2u) & 15u) << 8u);
    if (corners != 0u) {
        // Bands from the shore outward: wide, half of that, then 5% wider than the second.
        float w1 = VlownParams.y;
        float w2 = w1 * 0.5;
        float w3 = w2 * 1.05;
        float gap = 0.05;
        float lo2 = w1 + gap;
        float lo3 = lo2 + w2 + gap;

        // Slow flowing noise bends every band away from the block grid and keeps it moving.
        vec2 flow = vec2(time * 0.11, -time * 0.07);
        float nA = vlownFbm(worldPos * 1.5 + flow);
        float nB = vlownFbm(worldPos * 2.6 - flow * 1.3 + 7.1);
        float lap = sin(time * 1.2 + dot(worldPos, vec2(0.9, 0.6)) * 1.7 + nA * 6.2832);
        float d = vlownShoreDistance(faceLocal, corners) + (nA - 0.5) * 0.34 + (nB - 0.5) * 0.14 + lap * 0.05;
        float d2 = d + (nB - 0.5) * 0.18 + sin(time * 0.9 + nB * 6.2832) * 0.03;
        float d3 = d - (nB - 0.5) * 0.22 + sin(time * 1.4 + nA * 6.2832 + 2.0) * 0.04;

        float density = 0.82 + 0.18 * vlownNoise(worldPos * 3.2 + flow * 2.0);
        float c1 = 1.0 - smoothstep(w1 - 0.035, w1, d);
        float c2 = vlownBand(d2, lo2, lo2 + w2, 0.04);
        float c3 = vlownBand(d3, lo3, lo3 + w3, 0.03);

        float f1 = vlownDither(c1 * 0.88 * density, threshold);
        float f2 = vlownDither(c2 * 0.62 * density, threshold);
        // The outer band is a 1-bit dither on the same grid: dots that thin out towards the open water.
        float t3 = clamp((d3 - lo3) / w3, 0.0, 1.0);
        float f3 = step(threshold, c3 * mix(0.9, 0.35, t3) * (0.75 + 0.5 * vlownNoise(worldPos * 5.0 - flow)));

        float shore = max(f1, max(f2, f3));
        vec3 col1 = vec3(0.91, 0.96, 0.98);
        vec3 col2 = vec3(0.80, 0.92, 0.97);
        vec3 col3 = vec3(0.95, 0.99, 1.0);
        vec3 shoreColor = mix(col2, col3, step(f2, f3));
        shoreColor = mix(shoreColor, col1, step(max(f2, f3), f1));
        shoreColor *= light * (0.84 + 0.16 * shore);
        color = mix(color, vec4(shoreColor, 0.93), shore);
    }

    vec2 swim = vlownSwim(worldPos, time);
    if (swim.x > 0.0) {
        float foam = vlownDither(swim.x, threshold);
        color = mix(color, vec4(vec3(0.93, 0.97, 0.98) * light * (0.84 + 0.16 * foam), 0.93), foam);
    }
    if (swim.y > 0.0) {
        color.rgb += light * 0.14 * vlownDither(swim.y, threshold);
    }
    return color;
}
