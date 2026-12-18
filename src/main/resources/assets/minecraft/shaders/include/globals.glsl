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
    // Vlown: x = dither cell size, y = base foam band width in blocks, z = clock in seconds, w = 1 when foam takes the biome colour.
    vec4 VlownParams;
    // Vlown: wave field of the water, one byte per cell. 112 x 112 cells, 8 per block, row by row.
    // VlownGridInfo: xy = wrapped world block x and z of cell 0, z = 1 when the field is valid, w = 1 when any water is moving.
    vec4 VlownGridInfo;
    ivec4 VlownGrid[784];
    // Vlown: coverage of the disturbed water, 56 x 56 cells of four bits (the foam line is its 0.5 contour).
    ivec4 VlownFront[98];
    // Vlown clouds: x = enabled, y = pixel size in screen pixels, z = band softness, w = band count.
    vec4 VlownCloud;
    // Vlown clouds: xyz = direction towards the light (sun or moon), w = daylight 0..1.
    vec4 VlownSun;
    // Vlown clouds: xy = absolute cloud cell of the camera cell (mod 256), z = cloud chance per cell, w = size scale.
    vec4 VlownCloudCell;
    // Vlown clouds: x = pixel grid size in framebuffer pixels (1 = off). y = bloom strength (post effect).
    vec4 VlownCloudGrid;
    // Vlown ground fog: x = strength (0 = off), y = camera height in the world, z = thickness of the layer,
    // w = patch threshold (higher = sparser).
    vec4 VlownFog0;
    // Vlown ground fog: rgb = colour, w = world height of byte 0 in VlownFogHeight.
    vec4 VlownFog1;
    // Vlown ground fog: xy = camera block x and z wrapped to 1024. zw = rim light: strength (0 = off) and the width of the rim (post effect).
    vec4 VlownFog2;
    // Vlown ground fog: x = 1 / size of a height grid cell in blocks (0.125 on the surface, 0.5 in caves), y = 1 in caves,
    // z = noise frequency factor (1 on the surface, 2 in caves),
    // w = size of a stickman pixel in framebuffer pixels (0 = off, post effect vlown:stick).
    vec4 VlownFog3;
    // Vlown ground fog: xy = wrapped x and z of a disturbance (the player, then the trail behind), z = its age 0..1
    // (above 1 = unused).
    vec4 VlownFogStamp[24];
    // Vlown ground fog: height of the ground, 32 x 32 cells of 8 blocks (cell k = row * 32 + column, wrapped), one byte per
    // cell, little endian in each int. The world height is VlownFog1.w + byte.
    ivec4 VlownFogHeight[64];
    // Vlown glow editor: x = number of entries.
    vec4 VlownGlowInfo;
    // Vlown glow: atlas rect of the texture (u0, v0, u1, v1).
    vec4 VlownGlowRect[128];
    // Vlown glow: x = intensity 0.25..8, y = threshold (+2 when lit in the dark), z = radius 0..3, w = visible distance.
    vec4 VlownGlowParam[128];
    // Vlown glow: 256 bit mask of glowing texels, two vectors per entry.
    ivec4 VlownGlowMask[256];
    // Vlown glow: per cell of an 8 x 8 grid over the atlas, a 128 bit set (x, y, z, w) of the entries touching it.
    ivec4 VlownGlowCell[64];
};

#endif
