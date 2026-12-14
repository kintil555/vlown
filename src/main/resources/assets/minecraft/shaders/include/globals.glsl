#ifndef MINECRAFT_GLOBALS_GLSL
#define MINECRAFT_GLOBALS_GLSL

layout(std140) uniform Globals {
    ivec3 CameraBlockPos;
    float GlintAlpha;
    vec3 CameraOffset;
    float GameTime;
    vec2 ScreenSize;
    int MenuBlurRadius;
    int UseRgss;
    // Vlown: x = dither cell size, y = base foam band width in blocks, z = clock in seconds.
    vec4 VlownParams;
    // Vlown: xy = wrapped world x and z, w = strength (0 = unused).
    // Slots 0-3 swimmers (z = heading angle), 4-9 splashes (z = age), 10-31 trail points (z = age).
    vec4 VlownRipples[32];
};

#endif
