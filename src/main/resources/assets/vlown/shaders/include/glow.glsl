// User painted glow (see Glow.java). Include after minecraft:globals.glsl.

// Entry of the block texture under this atlas coordinate, or -1.
int vlownGlowFind(vec2 uv) {
    ivec2 cell = clamp(ivec2(uv * 8.0), ivec2(0), ivec2(7));
    uvec2 bits = uvec2(VlownGlowCell[cell.y * 8 + cell.x].xy);
    for (int word = 0; word < 2; word++) {
        for (uint m = bits[word]; m != 0u; m &= m - 1u) {
            // Index of the lowest set bit: the exponent of that power of two as a float.
            int i = word * 32 + int((floatBitsToUint(float(m & (~m + 1u))) >> 23) - 127u);
            vec4 r = VlownGlowRect[i];
            if (all(greaterThanEqual(uv, r.xy)) && all(lessThan(uv, r.zw))) {
                return i;
            }
        }
    }
    return -1;
}

bool vlownGlowPainted(int i, vec2 uv, vec3 texel) {
    vec4 r = VlownGlowRect[i];
    ivec2 p = clamp(ivec2((uv - r.xy) / (r.zw - r.xy) * 16.0), ivec2(0), ivec2(15));
    int bit = p.y * 16 + p.x;
    int word = bit >> 5;
    ivec4 mask = VlownGlowMask[i * 2 + (word >> 2)];
    if (((mask[word & 3] >> (bit & 31)) & 1) == 0) {
        return false;
    }
    float threshold = mod(VlownGlowParam[i].y, 2.0);
    return max(texel.r, max(texel.g, texel.b)) >= threshold - 0.001;
}

bool vlownGlowDark(int i) {
    return VlownGlowParam[i].y >= 1.5;
}

// Alpha code 208..239 = radius (0..3) * 8 + intensity level (0..7); 0 when faded out by distance.
float vlownGlowAlpha(int i, float dist) {
    vec4 p = VlownGlowParam[i];
    float fade = 1.0 - smoothstep(p.w * 0.75, p.w, dist);
    // A 2 x 2 pattern mixes neighbouring levels; the bloom extract averages 2 x 2 pixels, so fractions survive.
    int level = int(floor(p.x * fade + vlownBayer2(gl_FragCoord.xy) + 0.125));
    if (level < 1) {
        return 0.0;
    }
    return float(208 + int(p.z) * 8 + level - 1) / 255.0;
}
