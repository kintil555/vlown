// The terrain shaders write this alpha on the bright texels of glowing blocks; the bloom post effect looks for it.
const float VLOWN_BLOOM_ALPHA = 250.0 / 255.0;

// Dim blocks (type 0, bit 3): magma veins, sculk dots, amethyst and ice highlights, crying obsidian tears.
// Faint glow (bit 4: ice) has its own alpha, which the extract pass weakens.
const float VLOWN_BLOOM_FAINT_ALPHA = 248.0 / 255.0;

bool vlownFaint(uint type) {
    return (type & 3u) == 0u && (type & 16u) != 0u;
}

bool vlownSoftGlows(uint type, vec3 t) {
    if ((type & 3u) != 0u || (type & 8u) == 0u) {
        return false;
    }
    bool orange = t.r > 0.6 && t.r - t.b > 0.35;
    bool cyan = t.g > 0.4 && t.b > 0.4 && t.r < 0.3;
    bool pale = t.b > 0.82 && t.b >= t.r;
    bool violet = t.b > 0.45 && t.r > 0.2 && t.g < 0.15;
    return orange || cyan || pale || violet;
}

bool vlownGlows(uint type, vec3 texel) {
    if (vlownSoftGlows(type, texel)) {
        return true;
    }
    bool marked = (type & 3u) == 0u ? (type & 4u) != 0u : ((type & 3u) == 1u && ((type >> 2u) & 7u) >= 6u);
    // Only the bright part of the texture: the iron frame of a lantern does not glow.
    return marked && max(texel.r, max(texel.g, texel.b)) > 0.62;
}
