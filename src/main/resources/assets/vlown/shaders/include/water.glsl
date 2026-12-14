// Toon water, dithered cutout shore foam and procedural swim wake. Needs minecraft:globals.glsl (VlownParams, VlownRipples).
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

// Positions are wrapped to 1024 blocks, so differences wrap as well.
vec2 vlownDelta(vec2 a, vec2 b) {
    vec2 d = a - b;
    return d - 1024.0 * floor(d / 1024.0 + 0.5);
}

// Entry splashes and wake emitters from the Globals block.
// x = foam density, y = water disturbance density; both 0..1 and cut out with a Bayer dither by the caller.
// Every wake emitter is a ring wave that spreads out from where it was dropped and fades. The rings of a moving
// swimmer add up: where they overlap along the envelope the crests stack into the arms of a V, and between the
// arms they cancel. Nothing is attached to the swimmer, so a stopped or turning player leaves the waves alone.
vec2 vlownSwim(vec2 p, float time) {
    float foam = 0.0;
    float tint = 0.0;
    float wave = 0.0;
    for (int i = 0; i < 64; i++) {
        vec4 r = VlownRipples[i];
        if (r.w <= 0.0) {
            continue;
        }
        vec2 dl = vlownDelta(p, r.xy);
        float d2 = dot(dl, dl);
        if (i < 6) {
            // Entry splash: a ragged burst of foam that spreads out and breaks up.
            if (d2 > 25.0) {
                continue;
            }
            float d = sqrt(d2);
            vec2 dir = dl / max(d, 0.001);
            float age = r.z;
            float strength = r.w;
            float k = 1.0 - clamp(age / (1.1 + 0.6 * strength), 0.0, 1.0);
            float reach = 0.22 + (1.0 - exp(-age * 3.2)) * (0.7 + 0.9 * strength);
            float rag = vlownNoise(dir * 1.8 + vec2(float(i) * 3.1, age * 0.8)) * 0.7
                + vlownNoise(dir * 4.0 + vec2(age * 1.5, float(i))) * 0.3;
            float edgeR = reach * (0.65 + 0.7 * rag);
            float disk = (1.0 - smoothstep(edgeR * 0.35, edgeR, d)) * k * k;
            float speck = vlownNoise(p * 9.0 + vec2(age * 2.5, float(i)));
            foam = max(foam, disk * smoothstep(0.25, 0.6, speck + 0.45 * k));
            float rim = (1.0 - smoothstep(0.0, 0.07 + 0.05 * age, abs(d - edgeR))) * smoothstep(0.5, 0.75, rag) * k;
            foam = max(foam, rim);
            float ringWarp = (vlownNoise(dir * 2.5 + vec2(float(i), age * 0.7)) - 0.5) * 1.2;
            float ringH = cos(15.0 * d - age * 10.0 + ringWarp * 3.0);
            float ringAmp = k * exp(-d * 1.4) * smoothstep(edgeR * 0.3, edgeR * 0.8, d)
                * (1.0 - smoothstep(edgeR * 1.5, edgeR * 2.2, d)) * smoothstep(0.3, 0.55, rag);
            foam = max(foam, ringAmp * smoothstep(0.7, 0.9, ringH));
            tint = max(tint, ringAmp * smoothstep(0.2, 0.6, ringH) * 0.6);
            float shake = smoothstep(0.3, 0.7, vlownNoise(p * 3.0 - vec2(age, 0.0)));
            tint = max(tint, (1.0 - smoothstep(edgeR * 0.8, edgeR * 1.5, d)) * k * 0.45 * shake);
        } else {
            float age = r.z;
            float strength = r.w;
            // Faster swimmers leave waves that live longer.
            float life = 1.4 + 1.6 * strength;
            if (age > life) {
                continue;
            }
            float k = 1.0 - age / life;
            float radius = 0.28 + age * 1.0;
            float limit = radius + 0.7;
            if (d2 > limit * limit) {
                continue;
            }
            float d = sqrt(d2);
            float x = d - radius;
            float env = exp(-x * x * 20.0);
            float gate = 0.7 + 0.6 * vlownNoise(p * 3.0 + vec2(float(i) * 1.7, time * 0.2));
            wave += strength * k * k * gate * env * cos(x * 18.0);
            // Small foam patch where the swimmer was: the centre trail, as long as the swimmer was fast.
            float spot = (1.0 - smoothstep(0.03, 0.2 + 0.05 * age, d)) * pow(k, 1.2) * strength;
            foam = max(foam, spot * smoothstep(0.2, 0.5, vlownNoise(p * 8.0 + vec2(time * 0.4, float(i))) + spot * 0.5));
        }
    }
    // Wave height into buckets: solid foam on stacked crests, a light dither on the slopes.
    foam = max(foam, smoothstep(1.4, 1.9, wave));
    tint = max(tint, smoothstep(0.5, 1.1, wave) * 0.7 + smoothstep(-0.6, -1.4, wave) * 0.3);
    return vec2(foam, tint);
}

vec4 vlownWater(vec4 color, vec4 texel, vec3 tint, uint flags, uint data, vec2 faceLocal, vec2 worldPos, vec3 light) {
    uint type = flags & 3u;
    float time = VlownParams.z;
    // The dither lives on the screen, so shapes on the water stay smooth and only their shading is dithered.
    // Foam is a hard cutout: a pixel is either solid foam or untouched water, like alpha clip with a Bayer mask.
    float cell = max(VlownParams.x, 1.0);
    float threshold = vlownBayer4(gl_FragCoord.xy / cell);
    float threshold2 = vlownBayer4(gl_FragCoord.xy / cell + vec2(2.0, 1.0));

    if (type == 2u) {
        float shade = vlownDither(dot(texel.rgb, vec3(0.299, 0.587, 0.114)), threshold);
        color.rgb = tint * (0.55 + 0.55 * shade);
        color.a = max(color.a, 0.74);
    }

    // Four 3-bit corner distances: the data byte plus four bits of the type byte.
    uint corners = data | (((flags >> 2u) & 15u) << 8u);
    if (corners != 0u) {
        float width = VlownParams.y;
        vec2 flow = vec2(time * 0.09, -time * 0.06);
        // The shore line wobbles with slow smooth noise, so it does not follow the block grid.
        float wobble = (vlownNoise(worldPos * 1.7 + flow) - 0.5) * 0.30
            + (vlownNoise(worldPos * 4.1 - flow * 1.7) - 0.5) * 0.08;
        float d = vlownShoreDistance(faceLocal, corners) + wobble;

        // Waves wash up and back. The phase differs along the coast.
        float phase = vlownNoise(worldPos * 0.8) * 6.2832;
        float lap = 0.5 + 0.5 * sin(time * 1.1 + phase);
        float reach = width * (0.75 + 0.35 * lap);

        // Density is 1 at the shore and falls to 0 outwards. Compared with the Bayer pattern it turns into
        // dots that start solid at the shore and thin out towards open water.
        float core = 1.0 - smoothstep(reach * 0.35, reach, d);
        float speckle = (1.0 - smoothstep(reach * 0.9, reach * 2.0, d)) * 0.4
            * (0.6 + 0.8 * vlownNoise(worldPos * 6.0 + flow * 3.0));
        // A thin ragged line follows the wash outward and fades as the wave retreats.
        float washAt = width * (0.9 + 0.7 * lap);
        float wash = (1.0 - smoothstep(0.0, 0.05, abs(d - washAt)))
            * (1.0 - lap * lap) * (0.5 + 0.5 * vlownNoise(worldPos * 7.0 - flow * 4.0));
        float density = max(core, max(speckle, wash * 0.8));

        float shore = step(threshold, density);
        vec3 shoreColor = vec3(0.95, 0.98, 1.0) * light * 0.95;
        color = mix(color, vec4(shoreColor, 0.95), shore);
    }

    vec2 swim = vlownSwim(worldPos, time);
    if (swim.y > 0.0) {
        color.rgb += light * 0.16 * step(threshold2, swim.y);
    }
    if (swim.x > 0.0) {
        float foam = step(threshold, swim.x);
        color = mix(color, vec4(vec3(0.97, 0.99, 1.0) * light * 0.97, 0.96), foam);
    }
    return color;
}
