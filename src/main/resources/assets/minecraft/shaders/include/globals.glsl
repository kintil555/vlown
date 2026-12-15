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
    // Vlown: coverage of the disturbed water, 60 x 60 cells of four bits (the foam line is its 0.5 contour).
    ivec4 VlownFront[113];
    // Vlown clouds: x = enabled, y = pixel size in screen pixels, z = band softness, w = band count.
    vec4 VlownCloud;
    // Vlown clouds: xyz = direction towards the light (sun or moon), w = daylight 0..1.
    vec4 VlownSun;
    // Vlown clouds: xy = absolute cloud cell of the camera cell (mod 256), z = cloud chance per cell, w = size scale.
    vec4 VlownCloudCell;
    // Vlown clouds: x = pixel grid size in framebuffer pixels (1 = off).
    vec4 VlownCloudGrid;
};

#endif
