// Toon water, dithered cutout shore foam and simulated swim waves. Needs minecraft:globals.glsl (VlownParams, VlownRipples).
float vlownBayer2(vec2 p) {
    p = floor(p);
    return fract(p.x * 0.5 + p.y * p.y * 0.75);
}

// 4x4 Bayer threshold in (0, 1).
float vlownBayer4(vec2 p) {
    return vlownBayer2(p * 0.5) * 0.25 + vlownBayer2(p) + 0.03125;
}

// Interleaved gradient noise: scatters sparse dots without rows, unlike the Bayer foam.
float vlownScatter(vec2 p) {
    return fract(52.9829189 * fract(dot(floor(p), vec2(0.06711056, 0.00583715))));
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

// Wave field of the water, simulated on the CPU (WaterInteraction): one byte per cell, 112 x 112 cells, 8 per block.
// The byte is the sigmoid of the wave height, so 0.5 is flat water.
const int VLOWN_N = 112;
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
    const int M = VLOWN_N / 2;
    if (c.x < 0 || c.y < 0 || c.x >= M || c.y >= M) {
        return 0.0;
    }
    int idx = c.y * M + c.x;
    int word = idx >> 3;
    int v = VlownFront[word >> 2][word & 3];
    return float((v >> (4 * (idx & 7))) & 15) * (1.0 / 15.0);
}

// Cubic B-spline weights: the sampled field has continuous curvature, so its contours are round, not blocky.
vec4 vlownSpline(float t) {
    float s = 1.0 - t;
    return vec4(s * s * s, 3.0 * t * t * t - 6.0 * t * t + 4.0, 3.0 * s * s * s - 6.0 * s * s + 4.0, t * t * t)
        * (1.0 / 6.0);
}

// Smooth sample of the wave height, for the shapes of the wake itself.
float vlownWaveSmooth(vec2 p) {
    vec2 q = vlownDelta(p, VlownGridInfo.xy) * VLOWN_RES - 0.5;
    ivec2 i = ivec2(floor(q));
    vec4 wx = vlownSpline(fract(q.x));
    vec4 wy = vlownSpline(fract(q.y));
    float sum = 0.0;
    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            sum += wx[x] * wy[y] * vlownGridCell(i + ivec2(x - 1, y - 1));
        }
    }
    return sum;
}

// Signed distance in blocks to the outline of the disturbed region (the 0.5 contour of its coverage), so the foam
// line has the same width everywhere. 1.0 means there is no outline nearby.
float vlownFrontDistance(vec2 p) {
    const float RES = VLOWN_RES * 0.5;
    vec2 local = vlownDelta(p, VlownGridInfo.xy);
    // No line along the border of the simulated window.
    float side = float(VLOWN_N) / VLOWN_RES;
    if (min(min(local.x, local.y), min(side - local.x, side - local.y)) < 1.25) {
        return 1.0;
    }
    vec2 q = local * RES - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = fract(q);
    vec4 wx = vlownSpline(f.x);
    vec4 wy = vlownSpline(f.y);
    // Derivatives of the same weights, for the slope of the coverage.
    vec4 dx = vec4(-(1.0 - f.x) * (1.0 - f.x), 3.0 * f.x * f.x - 4.0 * f.x, -3.0 * f.x * f.x + 2.0 * f.x + 1.0,
        f.x * f.x) * 0.5;
    vec4 dy = vec4(-(1.0 - f.y) * (1.0 - f.y), 3.0 * f.y * f.y - 4.0 * f.y, -3.0 * f.y * f.y + 2.0 * f.y + 1.0,
        f.y * f.y) * 0.5;
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            float v = vlownFrontCell(i + ivec2(x - 1, y - 1));
            sum += v * vec3(wx[x] * wy[y], dx[x] * wy[y], wx[x] * dy[y]);
        }
    }
    float slope = length(sum.yz) * RES;
    return slope > 0.05 ? (sum.x - 0.5) / slope : 1.0;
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
    float white = vlownWin(s, 0.62, 0.67);
    float a = max(max(0.157 * vlownWin(s, 0.05, 0.15), 0.39 * max(vlownWin(s, 0.15, 0.20), smoothstep(0.888, 0.912, s))),
        max(0.706 * light, white));
    return vec4(a, slope, light, white);
}

// Foam is white with the colour of the water in it, so it reads as foam on blue water. The water colour comes from
// the biome, so with biome foam on (VlownParams.w) the foam of a swamp is murky green, of a warm ocean cyan.
vec3 vlownFoamColor(vec3 tint, vec3 light) {
    vec3 hue = tint / max(max(tint.r, tint.g), max(tint.b, 0.001));
    vec3 white = vec3(0.96, 0.985, 1.0);
    vec3 biome = mix(white, hue, 0.58);
    biome = mix(biome, white, 0.14);
    return mix(mix(white, hue, 0.26), biome, VlownParams.w) * light * 0.97;
}

// The outer wash is a bright blue between the water and the white foam.
vec3 vlownWashColor(vec3 tint, vec3 light) {
    vec3 hue = tint / max(max(tint.r, tint.g), max(tint.b, 0.001));
    vec3 blue = vec3(0.50, 0.80, 1.0);
    return mix(mix(blue, hue, 0.25), mix(blue, hue, 0.7), VlownParams.w) * light * 0.95;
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

    // Flow direction of this block, zero for still water.
    uint code = (flags >> 2u) & 63u;
    float angle = (float(code) - 1.0) * 0.19634954;
    vec2 dir = code == 0u ? vec2(0.0) : vec2(cos(angle), sin(angle));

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
        vec2 wp = worldPos - push * 1.2 - dir * time * 0.6;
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
        float speckle = (1.0 - smoothstep(reach * 1.4, reach * 2.2, d)) * 0.3
            * (0.6 + 0.8 * vlownNoise(wp * 6.0 + flow * 3.0));
        // Third band: a light blue wash from the white strip out to a wavy edge, with no gap in between. The waves of
        // that edge travel along the coast while it washes in and out.
        // Whole numbers of waves per 1024 blocks, so the wrapped world position leaves no seam.
        float ripple = sin(wp.x * 4.712389 + time * 2.1) + sin(wp.y * 4.712389 - time * 1.7)
            + (vlownNoise(wp * 2.6 + flow * 5.0) - 0.5);
        float washAt = width * (2.1 + 0.5 * lap + 0.45 * ripple);
        float half3 = width * (0.42 + 0.16 * vlownNoise(wp * 3.0 - flow * 6.0));
        // Kept under one block, because only the water blocks next to the shore draw foam.
        float outer = min(max(washAt + half3 + width * 0.8, reach * 2.8), 0.98);
        // A sparse, even 15 percent from the white strip to the outer edge.
        float wash = (1.0 - smoothstep(outer - half3 * 0.3, outer, d)) * 0.15;
        float density = max(core, speckle);
        density = max(density, energy * (1.0 - smoothstep(0.0, reach * 1.6, d)) * 0.8);

        if (step(threshold, density) > 0.5) {
            color = vec4(vlownFoamColor(tint, light), 0.95);
        } else if (step(vlownScatter(gl_FragCoord.xy / cell), wash) > 0.5) {
            color = vec4(vlownWashColor(tint, light), max(color.a, 0.88));
        }
    }

    // Flowing water: streaky noise foam that slides downstream, in the same style as the shore foam: a hard cutout
    // in the screen-space Bayer pattern, with a sparse light blue wash around it. The noise is stretched along the flow.
    if (code != 0u && VlownParams.y > 0.0) {
        float u = dot(worldPos, dir) - time * 0.9;
        float v = dot(worldPos, vec2(-dir.y, dir.x));
        float streak = vlownNoise(vec2(u * 0.9, v * 3.5)) * 0.6 + vlownNoise(vec2(u * 2.1 + 9.0, v * 7.5 + 3.0)) * 0.4;
        // A slower patchy mask: the streaks come in bursts with calm water between them.
        float burst = vlownNoise(vec2(u * 0.35 + 4.0, v * 1.3));
        float density = smoothstep(0.54, 0.72, streak) * smoothstep(0.32, 0.58, burst) * 0.95;
        float washDensity = smoothstep(0.42, 0.54, streak) * smoothstep(0.25, 0.5, burst) * 0.18;
        if (step(threshold, density) > 0.5) {
            color = vec4(vlownFoamColor(tint, light), 0.95);
        } else if (step(vlownScatter(gl_FragCoord.xy / cell), washDensity) > 0.5) {
            color = vec4(vlownWashColor(tint, light), max(color.a, 0.88));
        }
    }

    // Waves from swimmers: the buckets of Wakes, cut out with the Bayer pattern like the shore foam, but in the
    // colour of the water: slopes are a greyer blue, crests a light blue, only the tops turn white-blue.
    if (VlownGridInfo.w > 0.5) {
        if (abs(dev) > 0.004) {
            float smoothField = vlownWaveSmooth(worldPos);
            vec4 look = vlownWakeLook(smoothField);
            if (look.x > 0.0 && step(threshold, look.x) > 0.5) {
                vec3 hue = tint / max(max(tint.r, tint.g), max(tint.b, 0.001));
                vec3 slopeCol = mix(hue * 0.78, vec3(0.62, 0.65, 0.69), 0.3) * light;
                vec3 lightCol = mix(hue * 0.85 + 0.15, vec3(0.77, 0.79, 0.82), 0.3) * light * 0.97;
                vec3 col = (slopeCol * look.y + lightCol * look.z + vlownFoamColor(tint, light) * look.w)
                    / max(look.y + look.z + look.w, 0.001);
                color = vec4(col, max(color.a, 0.92));
            }
        }

        // The white line on the outer edge of the wake (the arms of the V, the front of a splash): a thin contour of
        // the disturbed region. Its position wobbles a little with noise, and only its borders are dithered.
        vec2 wob = (vec2(vlownNoise(worldPos * 3.0 + vec2(time * 0.7, 0.0)),
            vlownNoise(worldPos * 3.0 + vec2(0.0, -time * 0.7) + 17.0)) - 0.5) * 0.07;
        float line = 1.0 - smoothstep(0.028, 0.048, abs(vlownFrontDistance(worldPos + wob)));
        if (step(threshold, line) > 0.5) {
            color = vec4(vlownFoamColor(tint, light), 0.96);
        }
    }
    return color;
}
