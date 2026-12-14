// Toon water, dithered cutout shore foam and simulated swim waves. Needs minecraft:globals.glsl (VlownParams, VlownRipples).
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

// Gradient of the shore distance (points away from the shore), length capped at 1.
vec2 vlownShoreGradient(vec2 p, uint bits) {
    p = clamp(p, 0.0, 1.0);
    float d00 = vlownCornerDistance(bits, 0u);
    float d10 = vlownCornerDistance(bits, 1u);
    float d01 = vlownCornerDistance(bits, 2u);
    float d11 = vlownCornerDistance(bits, 3u);
    vec2 g = vec2(mix(d10 - d00, d11 - d01, p.y), mix(d01 - d00, d11 - d10, p.x));
    float l = length(g);
    return l > 1.0 ? g / l : g;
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

// Wave field of the water, simulated on the CPU (WaterInteraction): one byte per cell, 120 x 120 cells, 8 per block.
// The byte is the sigmoid of the wave height, so 0.5 is flat water.
const int VLOWN_N = 120;
const float VLOWN_RES = 8.0;

float vlownGridCell(ivec2 c) {
    if (c.x < 0 || c.y < 0 || c.x >= VLOWN_N || c.y >= VLOWN_N) {
        return 0.5;
    }
    int idx = c.y * VLOWN_N + c.x;
    int word = idx >> 2;
    int v = VlownGrid[word >> 2][word & 3];
    return float((v >> (8 * (idx & 3))) & 255) * (1.0 / 255.0);
}

// Bilinear sample at a world position.
float vlownWaveField(vec2 p) {
    if (VlownGridInfo.z < 0.5) {
        return 0.5;
    }
    vec2 q = vlownDelta(p, VlownGridInfo.xy) * VLOWN_RES - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = fract(q);
    float a = vlownGridCell(i);
    float b = vlownGridCell(i + ivec2(1, 0));
    float c = vlownGridCell(i + ivec2(0, 1));
    float d = vlownGridCell(i + ivec2(1, 1));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// The buckets of the Wakes mod: flat water stays clear, slopes are translucent grey, the crests are white.
// x = opacity, y = 0 grey, 1 light grey, 2 white.
vec2 vlownWakeBucket(float s) {
    if (s < 0.05) return vec2(0.0, 0.0);
    if (s < 0.15) return vec2(0.16, 0.0);
    if (s < 0.20) return vec2(0.39, 0.0);
    if (s < 0.35) return vec2(0.70, 1.0);
    if (s < 0.52) return vec2(0.0, 0.0);
    if (s < 0.60) return vec2(0.70, 1.0);
    if (s < 0.70) return vec2(1.0, 2.0);
    if (s < 0.90) return vec2(0.70, 1.0);
    return vec2(0.39, 0.0);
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

    float field = vlownWaveField(worldPos);
    float dev = field - 0.5;

    // Waves pass under the shore foam: the pattern is carried along the slope of the wave field (push) and the
    // band swells where the water is moving (energy), so patches fuse and slide.
    vec2 push = vec2(0.0);
    float energy = 0.0;

    // Four 3-bit corner distances: the data byte plus four bits of the type byte.
    uint corners = data | (((flags >> 2u) & 15u) << 8u);
    if (corners != 0u) {
        if (VlownGridInfo.z > 0.5) {
            const float H = 0.25;
            float fx1 = vlownWaveField(worldPos + vec2(H, 0.0));
            float fx0 = vlownWaveField(worldPos - vec2(H, 0.0));
            float fz1 = vlownWaveField(worldPos + vec2(0.0, H));
            float fz0 = vlownWaveField(worldPos - vec2(0.0, H));
            push = clamp(-vec2(fx1 - fx0, fz1 - fz0) / (2.0 * H) * 3.0, vec2(-0.45), vec2(0.45));
            energy = clamp((abs(dev) + abs(fx1 - 0.5) + abs(fx0 - 0.5) + abs(fz1 - 0.5) + abs(fz0 - 0.5)) * 0.2 * 16.0,
                0.0, 1.0);
        }
        float width = VlownParams.y;
        vec2 wp = worldPos - push * 1.2;
        vec2 flow = vec2(time * 0.09, -time * 0.06);
        // The shore line wobbles with slow smooth noise, so it does not follow the block grid.
        float wobble = (vlownNoise(wp * 1.7 + flow) - 0.5) * 0.30
            + (vlownNoise(wp * 4.1 - flow * 1.7) - 0.5) * 0.08;
        float d = max(vlownShoreDistance(faceLocal, corners) + wobble - dot(push, vlownShoreGradient(faceLocal, corners)), 0.0);

        // Waves wash up and back. The phase differs along the coast.
        float phase = vlownNoise(wp * 0.8) * 6.2832;
        float lap = 0.5 + 0.5 * sin(time * 1.1 + phase);
        float reach = width * (0.75 + 0.35 * lap) * (1.0 + 0.8 * energy);

        // Density is 1 at the shore and falls to 0 outwards. Compared with the Bayer pattern it turns into
        // dots that start solid at the shore and thin out towards open water.
        float core = 1.0 - smoothstep(reach * 0.35, reach, d);
        float speckle = (1.0 - smoothstep(reach * 0.9, reach * 2.0, d)) * 0.4
            * (0.6 + 0.8 * vlownNoise(wp * 6.0 + flow * 3.0));
        // A thin ragged line follows the wash outward and fades as the wave retreats.
        float washAt = width * (0.9 + 0.7 * lap);
        float wash = (1.0 - smoothstep(0.0, 0.05, abs(d - washAt)))
            * (1.0 - lap * lap) * (0.5 + 0.5 * vlownNoise(wp * 7.0 - flow * 4.0));
        float density = max(core, max(speckle, wash * 0.8));
        density = max(density, energy * (1.0 - smoothstep(0.0, reach * 2.2, d)) * 0.9);

        float shore = step(threshold, density);
        vec3 shoreColor = vec3(0.95, 0.98, 1.0) * light * 0.95;
        color = mix(color, vec4(shoreColor, 0.95), shore);
    }

    // Waves from swimmers. The slopes and crests are cut out with the Bayer pattern but only tint the water:
    // crests lighten it, troughs darken it, so the wake stays part of the surface.
    if (abs(dev) > 0.004) {
        vec2 bucket = vlownWakeBucket(field);
        if (bucket.x > 0.0 && step(threshold, bucket.x) > 0.5) {
            float amt = bucket.y > 1.5 ? 0.5 : (bucket.y > 0.5 ? 0.38 : 0.22);
            vec3 lit = min(color.rgb * 1.22 + light * 0.06, vec3(1.0));
            vec3 shade = color.rgb * 0.8;
            color.rgb = mix(color.rgb, dev > 0.0 ? lit : shade, amt);
        }

        // White foam only on the outer edge of the disturbed water (the arms of the V, the front of a splash):
        // a crest with calm water within a few cells. The sample radius and the gate move with time, so the
        // line breaks up and flows instead of sitting still.
        if (abs(dev) > 0.012) {
            float r = 0.22 + 0.18 * vlownNoise(worldPos * 5.0 + vec2(time * 0.8, -time * 0.6));
            float calm = 0.0;
            for (int k = 0; k < 6; k++) {
                float a = 1.0472 * float(k) + time * 0.4;
                vec2 o = vec2(cos(a), sin(a)) * r;
                calm += step(abs(vlownWaveField(worldPos + o) - 0.5), 0.012);
            }
            float edge = clamp(calm / 3.0, 0.0, 1.0) * smoothstep(0.012, 0.04, abs(dev));
            float gate = clamp(0.35 + 0.9 * vlownNoise(worldPos * 6.0 + vec2(-time * 1.3, time * 0.8)), 0.0, 1.0);
            if (step(threshold, edge * gate) > 0.5) {
                color = vec4(vec3(0.97, 0.99, 1.0) * light * 0.97, 0.96);
            }
        }
    }
    return color;
}
