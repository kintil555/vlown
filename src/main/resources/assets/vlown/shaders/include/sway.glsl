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
    float strength = float(data >> 4u) / 15.0 * 0.3;
    float t = GameTime * 1200.0 * (0.5 + float(data & 15u) * 0.22);
    float wave = 0.5 + 0.5 * sin(dot(world, vec2(74.0, 30.0) * STEP) - t * 1.1);
    float phase = dot(world, vec2(41.0, 67.0) * STEP);
    float along = strength * (0.2 + 0.8 * wave * wave + 0.2 * sin(t * 2.3 + phase));
    float across = strength * 0.2 * sin(t * 1.7 + phase * 2.0);
    return along * vec2(0.93, 0.37) + across * vec2(-0.37, 0.93);
}

// Kinds 6 and 7 are the glowing twins of 3 and 2 (Sway.SWING_GLOW, Sway.HANGING_GLOW).
uint vlownKind(uint type) {
    uint kind = (type >> 2u) & 7u;
    return kind == 6u ? 3u : (kind == 7u ? 2u : kind);
}

// How far a vertex leans, in multiples of the wind offset; y is block-local. Twin of Sway.height in Java.
// Kinds: 1 ground plant, 2 hanging plant.
float vlownHeight(uint type, float y) {
    uint kind = vlownKind(type);
    float depth = float((type >> 5u) & 7u);
    float height = 0.0;
    if (kind == 1u) {
        height = depth + y;
    } else if (kind == 2u) {
        height = depth + 1.0 - y;
    }
    return clamp(height, 0.0, 2.5);
}

// local is the vertex position inside its block, 0 to 1. Kinds 3 (chain, lantern, ceiling sign), 4 (wall hanging
// sign) and 5 (standing sign) move as rigid bodies: no vertex moves relative to the others. ANGLE twin: Sway.ANGLE.
vec3 vlownSway(vec3 world, uint type, uint data, vec3 local) {
    uint kind = vlownKind(type);
    if (kind <= 2u) {
        vec2 wind = vlownWind(world.xz, data);
        if (kind == 0u) {
            // Foliage flutters in place and leans downwind.
            return vlownFlutter(world, data) * 0.7 + vec3(wind.x, 0.0, wind.y) * 0.5;
        }
        return vec3(wind.x, 0.0, wind.y) * vlownHeight(type, local.y);
    }
    // One wind value for the whole block, taken at its centre.
    vec2 centre = floor(world.xz - local.xz + 0.5) + 0.5;
    vec2 wind = vlownWind(centre, data);
    float mag = length(wind);
    float pivotY = kind == 4u ? 0.875 : (kind == 5u ? 0.0 : 1.0 + float((type >> 5u) & 7u));
    if (mag < 1.0e-5 || (kind == 4u && local.y >= 0.874)) {
        return vec3(0.0);
    }
    // A standing sign tilts downwind, the others swing downwind: opposite rotation.
    float angle = (kind == 5u ? -0.6 : 0.6) * mag;
    vec3 axis = vec3(-wind.y, 0.0, wind.x) / mag;
    vec3 r = vec3(local.x - 0.5, local.y - pivotY, local.z - 0.5);
    vec3 rotated = r * cos(angle) + cross(axis, r) * sin(angle) + axis * dot(axis, r) * (1.0 - cos(angle));
    return rotated - r;
}
