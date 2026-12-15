// Ground fog: a low layer of sparse, drifting patches, soft and volumetric, with its transparency dithered by the screen-space Bayer pattern.
// Needs minecraft:globals.glsl and vlown:water.glsl (hash, Bayer, vlownDelta).
//
// The fog is a layer of VlownFog0.z blocks on the ground of the world (VlownFogHeight), independent of the camera.
// Each terrain fragment integrates the density along the ray from the camera to the fragment, so the fog is seen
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

// One cell of the ground height grid (see VlownFogHeight in globals.glsl), in blocks above VlownFog1.w.
float vlownFogCell(ivec2 c) {
    int k = ((c.y & 31) << 5) | (c.x & 31);
    int w = VlownFogHeight[k >> 4][(k >> 2) & 3];
    return float((w >> ((k & 3) * 8)) & 255);
}

// World height of the ground at a wrapped world position, smoothly interpolated between the cells of 8 blocks.
// It only depends on the world, never on the camera. 128 cells wrap exactly like the 1024 block world positions.
float vlownGroundHeight(vec2 wp) {
    vec2 cp = wp * 0.125 - 0.5;
    ivec2 i0 = ivec2(floor(cp));
    vec2 f = fract(cp);
    float a = vlownFogCell(i0);
    float b = vlownFogCell(i0 + ivec2(1, 0));
    float c = vlownFogCell(i0 + ivec2(0, 1));
    float d = vlownFogCell(i0 + ivec2(1, 1));
    return VlownFog1.w + mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

vec3 vlownGroundFog(vec3 rgb, vec3 rel) {
    if (VlownFog0.x <= 0.0) {
        return rgb;
    }
    float len = length(rel);
    if (len < 0.05) {
        return rgb;
    }
    // The fog is a layer of VlownFog0.z blocks lying on the ground of the world: at every point its height above the
    // ground comes from the height grid. The camera only decides where the ray starts, so moving it up or down
    // changes nothing about where the fog is.
    float camY = VlownFog0.y;
    float thick = VlownFog0.z;
    float gCam = vlownGroundHeight(VlownFog2.xy) - camY;
    float gEnd = vlownGroundHeight(VlownFog2.xy + rel.xz) - camY;
    // Where the ray can meet the layer: between the ground at its two ends, with some room for hills in between.
    float yLow = min(gCam, gEnd) - 3.0;
    float yHigh = max(gCam, gEnd) + thick + 3.0;
    float t0 = 0.0;
    float t1 = 1.0;
    if (abs(rel.y) > 0.0001) {
        float ta = yLow / rel.y;
        float tb = yHigh / rel.y;
        t0 = max(0.0, min(ta, tb));
        t1 = min(1.0, max(ta, tb));
    } else if (yLow > 0.0 || yHigh < 0.0) {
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
        vec2 wp = VlownFog2.xy + p.xz;
        // Height above the ground; the layer starts a little under the top of the ground.
        float h = (p.y - (vlownGroundHeight(wp) - camY) + 0.3) / thick;
        if (h < -0.3) {
            continue;
        }
        vec3 part = vlownFogParting(wp);
        float d = vlownFogDensity(wp, p.y + camY, VlownParams.z, part);
        // Thick on the ground, with billowing tops that rise higher where the fog is dense.
        float v = 1.0 - smoothstep(0.0, 0.45 + 0.75 * d, max(h, 0.0));
        tau += d * v;
    }
    // At least a couple of blocks of fog, so the fog on the ground right next to the player shows as well and
    // does not depend on whether the view is down (short ray) or towards the horizon (long ray).
    float path = max((t1 - t0) * len, 2.5);
    tau *= path / float(FOG_STEPS) * 0.45 * VlownFog0.x;
    // The height grid reaches 128 blocks; only at its far end does the fog fade out.
    float far = 1.0 - smoothstep(104.0, 128.0, len);
    float alpha = (1.0 - exp(-tau)) * 0.85 * far;
    // Screen-space Bayer dither, like the foam: the alpha is rounded to a few steps and neighbouring steps mix in the
    // pattern. The fog volume stays soft, and its transparency is visibly dithered. The cell is the Dither size setting.
    const float DITHER_STEPS = 6.0;
    float cell = max(VlownParams.x, 1.0);
    alpha = floor(alpha * DITHER_STEPS + vlownBayer4(gl_FragCoord.xy / cell)) / DITHER_STEPS;
    return mix(rgb, VlownFog1.rgb, alpha);
}

// Rim light: a soft, translucent glow along the outer edges of blocks. The mesh marks, per block, which of its six sides
// are not covered by another full block (bits 2-7 of the type byte of a plain block, order W, E, N, S, down, up). An edge
// of a face glows when the block on the other side of that edge is open, so corners and silhouettes get a rim while
// flat ground and inner corners stay clean. The face and the position inside the block come from the derivatives of
// the camera-relative position, so no other vertex data is needed.
// The glow is not white: it is the colour the block already has (texture, biome tint and vertex tint are all in rgb),
// brought up to full brightness, and it is only blended in part so the surface stays visible through it. Its
// strength follows the depth: strongest close up, fading out with the distance to the camera.
float vlownEdgeGlow(float dist, float width, float aa) {
    float t = clamp(dist / max(width, aa), 0.0, 1.0);
    float g = 1.0 - t;
    return g * g;
}

vec3 vlownRim(vec3 rgb, vec3 rel, vec3 light, uint type) {
    float strength = VlownFog2.z;
    if (strength <= 0.0 || (type & 3u) != 0u) {
        return rgb;
    }
    uint mask = (type >> 2u) & 63u;
    float len = length(rel);
    if (mask == 0u || len < 0.05 || len > 128.0) {
        return rgb;
    }
    vec3 n = cross(dFdx(rel), dFdy(rel));
    float nl = length(n);
    if (nl < 1.0e-12) {
        return rgb;
    }
    vec3 an = abs(n / nl);
    // Position inside the block: the camera block is a whole number, so only the camera offset matters.
    vec3 f = fract(rel - CameraOffset);
    // The gradient reaches a few times the configured width, and is at least about two pixels wide, however far away.
    vec3 aa = fwidth(rel);
    float glow = 0.0;
    if (an.x < 0.5) {
        float w = max(VlownFog2.w * 4.0, 2.0 * aa.x);
        if ((mask & 1u) != 0u) { glow = max(glow, vlownEdgeGlow(f.x, w, aa.x)); }
        if ((mask & 2u) != 0u) { glow = max(glow, vlownEdgeGlow(1.0 - f.x, w, aa.x)); }
    }
    if (an.z < 0.5) {
        float w = max(VlownFog2.w * 4.0, 2.0 * aa.z);
        if ((mask & 4u) != 0u) { glow = max(glow, vlownEdgeGlow(f.z, w, aa.z)); }
        if ((mask & 8u) != 0u) { glow = max(glow, vlownEdgeGlow(1.0 - f.z, w, aa.z)); }
    }
    if (an.y < 0.5) {
        float w = max(VlownFog2.w * 4.0, 2.0 * aa.y);
        if ((mask & 16u) != 0u) { glow = max(glow, vlownEdgeGlow(f.y, w, aa.y)); }
        if ((mask & 32u) != 0u) { glow = max(glow, vlownEdgeGlow(1.0 - f.y, w, aa.y)); }
    }
    if (glow <= 0.0) {
        return rgb;
    }
    // Lit by the light of the spot, so caves keep dark edges, and faded out with the depth.
    float lit = clamp(max(light.r, max(light.g, light.b)), 0.0, 1.0);
    float depthFade = 1.0 - smoothstep(24.0, 128.0, len);
    float alpha = clamp(glow * strength * 1.2, 0.0, 0.65) * depthFade * lit;
    // The block's own colour at full brightness (hue kept), slightly warmed by the light colour.
    float peak = max(rgb.r, max(rgb.g, rgb.b));
    vec3 hue = rgb / max(peak, 0.05);
    vec3 lightHue = light / max(max(light.r, max(light.g, light.b)), 0.001);
    vec3 tint = clamp(hue * mix(vec3(1.0), lightHue, 0.35), 0.0, 1.0);
    return mix(rgb, tint, alpha);
}
