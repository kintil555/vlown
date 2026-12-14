// Wind displacement of leaves, plants and hanging objects. Needs minecraft:globals.glsl.
// Every spatial frequency is a multiple of 2 * PI / 1024, so wrapping the world
// position at 1024 blocks (also at y = 0) does not tear neighbouring faces apart.
vec3 vlownFlutter(vec3 world, uint data) {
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

// The wind of the breeze lines (WindGusts): gust waves travel downwind. Only low spatial frequencies, so a
// lantern or a sign moves as one rigid piece. Sway.wind in Java must stay identical.
vec2 vlownWind(vec2 world, uint data) {
    const float STEP = 6.28318530718 / 1024.0;
    float strength = float(data >> 4u) / 15.0 * 0.2;
    float t = GameTime * 1200.0 * (0.5 + float(data & 15u) * 0.22);
    float wave = 0.5 + 0.5 * sin(dot(world, vec2(74.0, 30.0) * STEP) - t * 1.1);
    float phase = dot(world, vec2(41.0, 67.0) * STEP);
    float along = strength * (0.2 + 0.8 * wave * wave + 0.2 * sin(t * 2.3 + phase));
    float across = strength * 0.2 * sin(t * 1.7 + phase * 2.0);
    return along * vec2(0.93, 0.37) + across * vec2(-0.37, 0.93);
}

// Height from the anchor for anchored kinds (1 ground, 2 hanging, 3 wall hanging sign); y is block-local.
float vlownHeight(uint type, float y) {
    uint kind = (type >> 2u) & 3u;
    float depth = float((type >> 4u) & 7u);
    float height = kind == 1u ? depth + y : (kind == 2u ? depth + 1.0 - y : 0.875 - y);
    return clamp(height, 0.0, 2.5);
}

vec3 vlownSway(vec3 world, uint type, uint data, float height) {
    vec2 wind = vlownWind(world.xz, data);
    if (((type >> 2u) & 3u) == 0u) {
        // Foliage flutters in place and leans downwind.
        return vlownFlutter(world, data) * 0.7 + vec3(wind.x, 0.0, wind.y) * 0.5;
    }
    return vec3(wind.x, 0.0, wind.y) * height;
}
