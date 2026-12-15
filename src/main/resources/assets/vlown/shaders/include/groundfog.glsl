// Ground fog: a low layer of sparse, drifting patches, drawn as a Bayer-dithered cutout like the foam.
// Needs minecraft:globals.glsl and vlown:water.glsl (hash, Bayer, vlownDelta).
//
// The fog is a slab (VlownFog0.y .. VlownFog0.z, relative to the camera) that follows the ground the player stands
// on. Each terrain fragment integrates the density along the ray from the camera to the fragment, so the fog is seen
// both from inside it and from above. The player and the trail behind it (VlownFogStamp) push the fog aside; the
// gap closes again as the stamps age.
const float VLOWN_TAU = 6.2831853;
const int VLOWN_FOG_STAMPS = 24;

// Value noise whose lattice repeats every `period` cells. World positions are wrapped to 1024 blocks, so with a
// frequency of period / 1024 cells per block the noise has no seam where the wrapping happens.
float vlownPNoise(vec2 p, int period) {
    ivec2 i = ivec2(floor(p));
    vec2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    ivec2 m = ivec2(period - 1);
    float a = vlownHash(i & m);
    float b = vlownHash((i + ivec2(1, 0)) & m);
    float c = vlownHash((i + ivec2(0, 1)) & m);
    float d = vlownHash((i + ivec2(1, 1)) & m);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// Density 0..1 of the fog patches at a wrapped world position. The motion uses whole numbers of cycles per 4096
// seconds (the clock wraps there) and per 1024 blocks (the world wraps there), so nothing jumps.
float vlownFogDensity(vec2 wp, float t) {
    vec2 push = vec2(0.0);
    float clear = 0.0;
    for (int i = 0; i < VLOWN_FOG_STAMPS; i++) {
        vec4 s = VlownFogStamp[i];
        if (s.z > 1.0) {
            continue;
        }
        vec2 d = vlownDelta(wp, s.xy);
        float r = 0.9 + 0.7 * s.z;
        float d2 = dot(d, d);
        if (d2 > 9.0 * r * r) {
            continue;
        }
        // Strong while fresh, gone when the stamp has aged out: the fog parts, then flows back.
        float w = exp(-d2 / (r * r)) * (1.0 - smoothstep(0.1, 1.0, s.z));
        push += d * (w / max(sqrt(d2), 0.05));
        clear += w;
    }
    vec2 q = wp - push * 1.1;

    // Two layers wander on closed paths in opposite senses, so the fog never settles into one direction.
    vec2 offA = 9.0 * vec2(sin(t * (VLOWN_TAU * 37.0 / 4096.0)), cos(t * (VLOWN_TAU * 29.0 / 4096.0) + 1.3));
    vec2 offB = -6.0 * vec2(cos(t * (VLOWN_TAU * 53.0 / 4096.0) + 2.1), sin(t * (VLOWN_TAU * 41.0 / 4096.0)));
    vec2 warp = 1.6 * vec2(sin(q.y * (VLOWN_TAU * 100.0 / 1024.0) + t * (VLOWN_TAU * 61.0 / 4096.0)),
        sin(q.x * (VLOWN_TAU * 83.0 / 1024.0) - t * (VLOWN_TAU * 47.0 / 4096.0) + 1.7));
    float base = vlownPNoise((q + offA + warp) * 0.125, 128) * 0.6
        + vlownPNoise((q + offB) * 0.25 + vec2(31.0, 17.0), 256) * 0.4;
    float thr = VlownFog0.w;
    float density = smoothstep(thr - 0.06, thr + 0.2, base);
    return density * (1.0 - min(clear, 1.0) * 0.92);
}

vec3 vlownGroundFog(vec3 rgb, vec3 rel) {
    if (VlownFog0.x <= 0.0) {
        return rgb;
    }
    float len = length(rel);
    if (len < 0.05) {
        return rgb;
    }
    float bottom = VlownFog0.y;
    float top = VlownFog0.z;
    float yLow = bottom - 6.0;
    float t0 = 0.0;
    float t1 = 1.0;
    if (abs(rel.y) > 0.0001) {
        float ta = yLow / rel.y;
        float tb = top / rel.y;
        t0 = max(0.0, min(ta, tb));
        t1 = min(1.0, max(ta, tb));
    } else if (yLow > 0.0 || top < 0.0) {
        return rgb;
    }
    if (t1 <= t0) {
        return rgb;
    }

    float cell = max(VlownParams.x, 1.0);
    float jitter = vlownBayer4(gl_FragCoord.xy / cell + vec2(3.0, 1.0));
    const int STEPS = 3;
    float tau = 0.0;
    for (int k = 0; k < STEPS; k++) {
        vec3 p = rel * mix(t0, t1, (float(k) + jitter) / float(STEPS));
        // Thickest on the ground, thinning out towards the top of the layer.
        float v = 1.0 - smoothstep(bottom + 0.15 * (top - bottom), top, p.y);
        if (v > 0.001) {
            tau += vlownFogDensity(VlownFog2.xy + p.xz, VlownParams.z) * v;
        }
    }
    tau *= (t1 - t0) * len / float(STEPS) * 0.35 * VlownFog0.x;
    float alpha = (1.0 - exp(-tau)) * 0.92;
    float hit = step(vlownBayer4(gl_FragCoord.xy / cell), alpha);
    return mix(rgb, VlownFog1.rgb, hit * 0.9);
}
