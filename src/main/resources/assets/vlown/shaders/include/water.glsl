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
    f = f * f * (3.0 - 2.0 * f);
    float a = vlownGridCell(i);
    float b = vlownGridCell(i + ivec2(1, 0));
    float c = vlownGridCell(i + ivec2(0, 1));
    float d = vlownGridCell(i + ivec2(1, 1));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float vlownFrontCell(ivec2 c) {
    if (c.x < 0 || c.y < 0 || c.x >= VLOWN_N || c.y >= VLOWN_N) {
        return 0.0;
    }
    int idx = c.y * VLOWN_N + c.x;
    int word = idx >> 5;
    int v = VlownFront[word >> 2][word & 3];
    return float((v >> (idx & 31)) & 1);
}

// Bilinear sample of the wave front mask: a soft band that follows the edge of the wake without gaps.
float vlownFront(vec2 p) {
    vec2 q = vlownDelta(p, VlownGridInfo.xy) * VLOWN_RES - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    float a = vlownFrontCell(i);
    float b = vlownFrontCell(i + ivec2(1, 0));
    float c = vlownFrontCell(i + ivec2(0, 1));
    float d = vlownFrontCell(i + ivec2(1, 1));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// The buckets of the Wakes mod, with soft transitions instead of hard cuts.
float vlownWin(float s, float lo, float hi) {
    const float E = 0.012;
    return smoothstep(lo - E, lo + E, s) * (1.0 - smoothstep(hi - E, hi + E, s));
}

// x = opacity of the bucket, yzw = weights of the three kinds of colour: slope, light crest, white crest.
vec4 vlownWakeLook(float s) {
    float slope = max(vlownWin(s, 0.05, 0.15), max(vlownWin(s, 0.15, 0.20), smoothstep(0.888, 0.912, s)));
    float light = max(vlownWin(s, 0.20, 0.35), max(vlownWin(s, 0.52, 0.60), vlownWin(s, 0.70, 0.90)));
    float white = vlownWin(s, 0.60, 0.70);
    float a = max(max(0.157 * vlownWin(s, 0.05, 0.15), 0.39 * max(vlownWin(s, 0.15, 0.20), smoothstep(0.888, 0.912, s))),
        max(0.706 * light, white));
    return vec4(a, slope, light, white);
}

// Foam is white with a bit of the water colour in it, so it reads as foam on blue water.
vec3 vlownFoamColor(vec3 tint, vec3 light) {
    vec3 hue = tint / max(max(tint.r, tint.g), max(tint.b, 0.001));
    return mix(vec3(0.96, 0.985, 1.0), hue, 0.26) * light * 0.97;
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
        color = mix(color, vec4(vlownFoamColor(tint, light), 0.95), shore);
    }

    // Waves from swimmers: the buckets of Wakes, cut out with the Bayer pattern like the shore foam, but in the
    // colour of the water: slopes are a greyer blue, crests a light blue, only the tops turn white-blue.
    if (VlownGridInfo.w > 0.5) {
        if (abs(dev) > 0.004) {
            vec4 look = vlownWakeLook(field);
            if (look.x > 0.0 && step(threshold, look.x) > 0.5) {
                vec3 hue = tint / max(max(tint.r, tint.g), max(tint.b, 0.001));
                vec3 slopeCol = mix(hue * 0.78, vec3(0.62, 0.65, 0.69), 0.3) * light;
                vec3 lightCol = mix(hue * 0.85 + 0.15, vec3(0.77, 0.79, 0.82), 0.3) * light * 0.97;
                vec3 col = (slopeCol * look.y + lightCol * look.z + vlownFoamColor(tint, light) * look.w)
                    / max(look.y + look.z + look.w, 0.001);
                color = vec4(col, max(color.a, 0.92));
            }
        }

        // The white line on the outer edge of the wake (the arms of the V, the front of a splash). It comes from
        // a mask made on the CPU, so it is one continuous band. Its position wobbles a little with noise, and the
        // dither only thins its borders: the core stays solid.
        vec2 wob = (vec2(vlownNoise(worldPos * 4.0 + vec2(time * 0.7, 0.0)),
            vlownNoise(worldPos * 4.0 + vec2(0.0, -time * 0.7) + 17.0)) - 0.5) * 0.10;
        float front = vlownFront(worldPos + wob);
        float density = clamp(front * 1.5, 0.0, 1.0);
        if (density > 0.0 && step(threshold, density) > 0.5) {
            color = vec4(vlownFoamColor(tint, light), 0.96);
        }
    }
    return color;
}
