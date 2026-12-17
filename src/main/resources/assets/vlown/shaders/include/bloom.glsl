// The terrain shaders write this alpha on the bright texels of glowing blocks; the bloom post effect looks for it.
const float VLOWN_BLOOM_ALPHA = 250.0 / 255.0;

bool vlownGlows(uint type, vec3 texel) {
    bool marked = (type & 3u) == 0u ? (type & 4u) != 0u : ((type & 3u) == 1u && ((type >> 2u) & 7u) >= 6u);
    // Only the bright part of the texture: the iron frame of a lantern does not glow.
    return marked && max(texel.r, max(texel.g, texel.b)) > 0.62;
}
