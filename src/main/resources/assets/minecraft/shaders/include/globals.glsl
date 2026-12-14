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
    // Vlown: wave field of the water, one byte per cell. 120 x 120 cells, 8 per block, row by row.
    // VlownGridInfo: xy = wrapped world block x and z of cell 0, z = 1 when the field is valid, w = 1 when any water is moving.
    vec4 VlownGridInfo;
    ivec4 VlownGrid[900];
    // Vlown: one bit per cell, set on the outer edge of the disturbed water (the foam line of wakes and splashes).
    ivec4 VlownFront[113];
};

#endif
