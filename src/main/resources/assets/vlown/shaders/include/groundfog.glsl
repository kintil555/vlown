// Ground fog: a low layer of sparse, drifting patches, soft and volumetric, with its transparency dithered by the screen-space Bayer pattern.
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

// Parts the fog around the player and the trail: x,y = displacement to sample from, z = how much is cleared.
vec3 vlownFogParting(vec2 wp) {
    vec2 push = vec2(0.0);
    float clear = 0.0;
    for (int i = 0; i < VLOWN_FOG_STAMPS; i++) {
        vec4 s = VlownFogStamp[i];
        // Used slots come first, so the first unused one ends the list.
        if (s.z > 1.0) {
            break;
        }
        vec2 d = vlownDelta(wp, s.xy);
        float r = 1.1 + 0.9 * s.z;
        float d2 = dot(d, d);
        if (d2 > 9.0 * r * r) {
            continue;
        }
        // Strong while fresh, gone when the stamp has aged out: the fog parts, then flows back.
        float w = exp(-d2 / (r * r)) * (1.0 - smoothstep(0.1, 1.0, s.z));
        push += d * (w / max(sqrt(d2), 0.05));
        clear += w;
    }
    return vec3(push * 1.3, min(clear, 1.0));
}

// Density 0..1 at a wrapped world position and height above the ground layer. The motion uses whole numbers of
// cycles per 4096 seconds (the clock wraps there) and per 1024 blocks (the world wraps there), so nothing jumps.
float vlownFogDensity(vec2 wp, float height, float t, vec3 part) {
    vec2 q = wp - part.xy;
    // Layers wander on closed paths in opposite senses, so the fog never settles into one direction. The height
    // shifts the pattern a little, so the fog differs from one level to the next and reads as a volume.
    vec2 offA = 9.0 * vec2(sin(t * (VLOWN_TAU * 37.0 / 4096.0)), cos(t * (VLOWN_TAU * 29.0 / 4096.0) + 1.3));
    vec2 offB = -6.0 * vec2(cos(t * (VLOWN_TAU * 53.0 / 4096.0) + 2.1), sin(t * (VLOWN_TAU * 41.0 / 4096.0)));
    vec2 offC = 4.0 * vec2(sin(t * (VLOWN_TAU * 71.0 / 4096.0) + 0.7), -cos(t * (VLOWN_TAU * 67.0 / 4096.0)));
    vec2 lift = vec2(0.9, -0.7) * height;
    vec2 warp = 2.0 * vec2(sin(q.y * (VLOWN_TAU * 100.0 / 1024.0) + t * (VLOWN_TAU * 61.0 / 4096.0)),
        sin(q.x * (VLOWN_TAU * 83.0 / 1024.0) - t * (VLOWN_TAU * 47.0 / 4096.0) + 1.7));
    float base = vlownPNoise((q + offA + warp + lift) * 0.0625, 64) * 0.5
        + vlownPNoise((q + offB + lift * 1.7) * 0.125 + vec2(31.0, 17.0), 128) * 0.3
        + vlownPNoise((q + offC - lift) * 0.25 + vec2(7.0, 53.0), 256) * 0.2;
    float thr = VlownFog0.w;
    float density = smoothstep(thr - 0.22, thr + 0.22, base);
    return density * (1.0 - part.z * 0.9) * (0.35 + 0.65 * base);
}

vec3 vlownGroundFog(vec3 rgb, vec3 rel) {
    if (VlownFog0.x <= 0.0) {
        return rgb;
    }
    float len = length(rel);
    if (len < 0.05) {
        return rgb;
    }
    // The fog lies on the terrain, not on the player: at the camera it sits on the ground the player stands on
    // (VlownFog0.y + 0.3), at the fragment it sits on the fragment's own height, and in between on the line
    // joining the two. A hill or valley far away therefore carries its own fog instead of the player's level.
    float thick = VlownFog0.z - VlownFog0.y;
    float groundCam = VlownFog0.y + 0.3;
    float groundEnd = clamp(rel.y, groundCam - 32.0, groundCam + 12.0);
    float lowest = min(groundCam, groundEnd) - 0.3;
    float highest = max(groundCam, groundEnd) - 0.3 + thick;
    float yLow = lowest - 6.0;
    float t0 = 0.0;
    float t1 = 1.0;
    if (abs(rel.y) > 0.0001) {
        float ta = yLow / rel.y;
        float tb = highest / rel.y;
        t0 = max(0.0, min(ta, tb));
        t1 = min(1.0, max(ta, tb));
    } else if (yLow > 0.0 || highest < 0.0) {
        return rgb;
    }
    if (t1 <= t0) {
        return rgb;
    }

    const int FOG_STEPS = 6;
    // Film-grain jitter, so the steps leave no layers.
    float jitter = vlownScatter(gl_FragCoord.xy);
    float tau = 0.0;
    for (int k = 0; k < FOG_STEPS; k++) {
        float s = mix(t0, t1, (float(k) + jitter) / float(FOG_STEPS));
        vec3 p = rel * s;
        float bottom = mix(groundCam, groundEnd, s) - 0.3;
        float h = max(p.y - bottom, 0.0) / thick;
        vec2 wp = VlownFog2.xy + p.xz;
        vec3 part = vlownFogParting(wp);
        float d = vlownFogDensity(wp, p.y, VlownParams.z, part);
        // Thick on the ground, with billowing tops that rise higher where the fog is dense.
        float v = 1.0 - smoothstep(0.0, 0.45 + 0.75 * d, h);
        tau += d * v;
    }
    // At least a couple of blocks of fog, so the fog on the ground right next to the player shows as well and
    // does not depend on whether the view is down (short ray) or towards the horizon (long ray).
    float path = max((t1 - t0) * len, 2.5);
    tau *= path / float(FOG_STEPS) * 0.45 * VlownFog0.x;
    // Only very far away does the fog fade out.
    float far = 1.0 - smoothstep(110.0, 240.0, len);
    float alpha = (1.0 - exp(-tau)) * 0.85 * far;
    // Screen-space Bayer dither, like the foam: the alpha is rounded to a few steps and neighbouring steps mix in the
    // pattern. The fog volume stays soft, and its transparency is visibly dithered. The cell is the Dither size setting.
    const float DITHER_STEPS = 6.0;
    float cell = max(VlownParams.x, 1.0);
    alpha = floor(alpha * DITHER_STEPS + vlownBayer4(gl_FragCoord.xy / cell)) / DITHER_STEPS;
    return mix(rgb, VlownFog1.rgb, alpha);
}

// Rim light: surfaces seen at a grazing angle are lightened towards the colour of the light they stand in. The
// normal comes from the screen-space derivatives of the camera-relative position, so no vertex data is needed.
// Like the fog and the foam the lightening is cut into steps with the Bayer pattern.
vec3 vlownRim(vec3 rgb, vec3 rel, vec3 light) {
    float strength = VlownFog2.z;
    float len = length(rel);
    if (strength <= 0.0 || len < 0.05) {
        return rgb;
    }
    vec3 n = cross(dFdx(rel), dFdy(rel));
    float nl = length(n);
    if (nl < 1.0e-9) {
        return rgb;
    }
    float facing = abs(dot(n / nl, rel / len));
    float rim = 1.0 - smoothstep(0.0, VlownFog2.w, facing);
    rim *= rim;
    // Fades with distance (derivatives get noisy there) and with the darkness of the spot, so caves stay dark.
    float lit = clamp(max(light.r, max(light.g, light.b)), 0.0, 1.0);
    rim *= (1.0 - smoothstep(64.0, 160.0, len)) * lit;
    const float RIM_STEPS = 4.0;
    float cell = max(VlownParams.x, 1.0);
    rim = floor(rim * RIM_STEPS + vlownBayer4(gl_FragCoord.xy / cell)) / RIM_STEPS;
    vec3 tint = mix(vec3(1.0), light / max(max(light.r, max(light.g, light.b)), 0.001), 0.5);
    return mix(rgb, tint, clamp(rim * strength * 10.0, 0.0, 0.85));
}
