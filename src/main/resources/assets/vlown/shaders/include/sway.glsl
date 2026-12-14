// Leaf displacement. Needs minecraft:globals.glsl.
// Every spatial frequency is a multiple of 2 * PI / 1024, so wrapping the world
// position at 1024 blocks (also at y = 0) does not tear neighbouring faces apart.
vec3 vlownSway(vec3 world, uint data) {
    const float STEP = 6.28318530718 / 1024.0;
    float strength = float(data >> 4u) / 15.0 * 0.13;
    float t = GameTime * 1200.0 * (0.5 + float(data & 15u) * 0.22);
    float gust = 0.65 + 0.35 * sin(t * 0.37 + (world.x + world.z) * (18.0 * STEP));
    // Depends only on world position, so neighbouring leaf faces stay joined.
    return strength * gust * vec3(
        sin(t + world.x * (212.0 * STEP) + world.z * (114.0 * STEP) + world.y * (147.0 * STEP)),
        0.4 * sin(t * 1.6 + world.x * (130.0 * STEP) + world.z * (310.0 * STEP)),
        0.7 * cos(t * 0.8 + world.z * (179.0 * STEP) + world.y * (212.0 * STEP)));
}
