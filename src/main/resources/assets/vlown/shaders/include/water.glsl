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

// Exact distance from a point on the face to the nearest solid neighbour, plus the direction away from it.
// Bits: W, E, N, S, NW, NE, SW, SE. Anything farther than one block is irrelevant for the thin foam.
vec3 vlownShore(vec2 p, uint bits) {
    const vec2 OFFSETS[8] = vec2[8](vec2(-1.0, 0.0), vec2(1.0, 0.0), vec2(0.0, -1.0), vec2(0.0, 1.0),
        vec2(-1.0, -1.0), vec2(1.0, -1.0), vec2(-1.0, 1.0), vec2(1.0, 1.0));
    p = clamp(p, 0.0, 1.0);
    vec3 shore = vec3(2.0, 0.0, 0.0);
    for (int i = 0; i < 8; i++) {
        if ((bits & (1u << uint(i))) != 0u) {
            vec2 away = p - clamp(p, OFFSETS[i], OFFSETS[i] + 1.0);
            float d = length(away);
            if (d < shore.x) {
                shore = vec3(d, d > 0.0001 ? away / d : vec2(0.0));
            }
        }
    }
    return shore;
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

// The buckets of the Wakes mod, with soft transitions instead of hard cuts.
float vlownWin(float s, float lo, float hi) {
    const float E = 0.012;
    return smoothstep(lo - E, lo + E, s) * (1.0 - smoothstep(hi - E, hi + E, s));
}

// x = opacity, y = share of the bucket's own colour (Wakes blends it with the water colour, mostly water),
// z = how white the crest is.
vec3 vlownWakeLook(float s) {
    float lo = vlownWin(s, 0.05, 0.15);
    float mid = max(vlownWin(s, 0.15, 0.20), smoothstep(0.888, 0.912, s));
    float light = max(vlownWin(s, 0.20, 0.35), max(vlownWin(s, 0.52, 0.60), vlownWin(s, 0.70, 0.90)));
    float white = vlownWin(s, 0.60, 0.70);
    float a = max(max(0.157 * lo, 0.39 * mid), max(0.706 * light, white));
    return vec3(a, max(0.3 * light, white), white);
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

    // One bit per solid neighbour.
    uint corners = data;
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
        // The shore line wobbles slightly with slow smooth noise.
        float wobble = ((vlownNoise(wp * 2.3 + flow) - 0.5) * 0.45
            + (vlownNoise(wp * 5.1 - flow * 1.7) - 0.5) * 0.2) * width;
        vec3 near = vlownShore(faceLocal, corners);
        float d = max(near.x + wobble - dot(push, near.yz) * width, 0.0);

        // Waves wash up and back. The phase differs along the coast.
        float phase = vlownNoise(wp * 0.8) * 6.2832;
        float lap = 0.5 + 0.5 * sin(time * 1.1 + phase);
        float reach = width * (0.8 + 0.3 * lap) * (1.0 + 0.6 * energy);

        // A thin solid strip against the block side with a short dotted fringe.
        float core = 1.0 - smoothstep(reach * 0.65, reach, d);
        float speckle = (1.0 - smoothstep(reach, reach * 1.5, d)) * 0.3
            * (0.6 + 0.8 * vlownNoise(wp * 6.0 + flow * 3.0));
        float washAt = width * (1.2 + 0.6 * lap);
        float wash = (1.0 - smoothstep(0.0, 0.03, abs(d - washAt)))
            * (1.0 - lap * lap) * (0.5 + 0.5 * vlownNoise(wp * 7.0 - flow * 4.0));
        float density = max(core, max(speckle, wash * 0.6));
        density = max(density, energy * (1.0 - smoothstep(0.0, reach * 1.6, d)) * 0.8);

        float shore = step(threshold, density);
        color = mix(color, vec4(vlownFoamColor(tint, light), 0.95), shore);
    }

    // Waves from swimmers, drawn like Wakes does it: translucent layers that take the colour of the water,
    // blended smoothly without dither. Only the crest turns white, and that white keeps some blue.
    if (abs(dev) > 0.004) {
        vec3 look = vlownWakeLook(field);
        if (look.x > 0.0) {
            vec3 own = mix(vec3(0.77, 0.80, 0.86), vlownFoamColor(tint, light), look.z);
            vec3 wake = mix(tint * 0.92, own, look.y);
            color.rgb = mix(color.rgb, wake, look.x);
        }

        // White line on the outer edge of the disturbed water (the arms of the V, the front of a splash):
        // a crest with calm water within a few cells. Fixed sample pattern, so the line is stable; only the
        // soft gate drifts with time, which makes the foam flow along the line.
        if (abs(dev) > 0.012) {
            float calm = 0.0;
            for (int k = 0; k < 6; k++) {
                float a = 1.0472 * float(k);
                calm += 1.0 - smoothstep(0.008, 0.02, abs(vlownWaveField(worldPos + vec2(cos(a), sin(a)) * 0.3) - 0.5));
            }
            float edge = smoothstep(0.5, 2.5, calm) * smoothstep(0.012, 0.04, abs(dev));
            float gate = 0.55 + 0.45 * vlownNoise(worldPos * 5.0 + vec2(-time * 1.0, time * 0.6));
            float foam = smoothstep(0.15, 0.5, edge * gate);
            color.rgb = mix(color.rgb, vlownFoamColor(tint, light), foam * 0.95);
            color.a = max(color.a, foam * 0.96);
        }
    }
    return color;
}
