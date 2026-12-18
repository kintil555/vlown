#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Stickman as a screen-space pixel sprite ("render smooth, then lower to a pixel grid"). entity.fsh draws the smooth 3D
// stickman as a flat key colour (red and blue full, green 0.0 front or 0.2 far side limbs). Here the screen is cut into
// cells of VlownFog3.w pixels and every cell is one sprite pixel:
//  1. a cell is a pixel when at least half of it is key colour,
//  2. front or far side by the larger share,
//  3. no stick cell above = highlight, none below = shade,
//  4. an empty cell next to a stick cell, and not in front of it, = 1 pixel outline.
// Colours are those of PX.PAL in the hires-to-pixel article. Alpha is never blended, so there is no halo.
uniform sampler2D InSampler;
uniform sampler2D MainDepthSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const vec3 PAL_F = vec3(238.0, 122.0, 28.0) / 255.0;
const vec3 PAL_B = vec3(184.0, 84.0, 26.0) / 255.0;
const vec3 PAL_HI = vec3(255.0, 178.0, 90.0) / 255.0;
const vec3 PAL_FS = vec3(214.0, 100.0, 14.0) / 255.0;
const vec3 PAL_BS = vec3(140.0, 62.0, 18.0) / 255.0;
const vec3 PAL_OL = vec3(40.0, 20.0, 10.0) / 255.0;

// Screen up in framebuffer rows. texCoord.y runs upwards (position * 0.5 + 0.5 in screentriangle.vsh). Flip to -1 if
// highlight and shade ever show swapped.
const int UP = 1;

vec4 colorAt(ivec2 p) {
    return texture(InSampler, (vec2(p) + 0.5) / InSize);
}

// 0 = not key colour, 1 = front, 2 = far side.
int keyClass(vec4 c) {
    if (c.r < 0.99 || c.b < 0.99 || c.g > 0.3) {
        return 0;
    }
    return c.g > 0.1 ? 2 : 1;
}

// Share of key colour in a cell and the larger class. Samples at most 4 x 4 points per cell.
// x = share of the cell that is key colour, y = 1 front or 2 far side (0 when empty).
vec2 cellInfo(ivec2 cell, int size) {
    int n = min(size, 4);
    float stride = float(size) / float(n);
    int hit = 0;
    int front = 0;
    int back = 0;
    for (int j = 0; j < n; j++) {
        for (int i = 0; i < n; i++) {
            ivec2 p = cell * size + ivec2(floor((vec2(i, j) + 0.5) * stride));
            int k = keyClass(colorAt(p));
            hit += k > 0 ? 1 : 0;
            front += k == 1 ? 1 : 0;
            back += k == 2 ? 1 : 0;
        }
    }
    return vec2(float(hit) / float(n * n), front >= back ? 1.0 : 2.0);
}

// Cheap test for the 3 x 3 cells around a pixel: any key colour at 2 x 2 points per cell.
bool anyNear(ivec2 cell, int size) {
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            ivec2 o = (cell + ivec2(i, j)) * size;
            for (int q = 0; q < 4; q++) {
                vec2 f = vec2(q & 1, q >> 1) * 0.5 + 0.25;
                if (keyClass(colorAt(o + ivec2(floor(f * float(size))))) > 0) {
                    return true;
                }
            }
        }
    }
    return false;
}

float depthAt(ivec2 p) {
    return texture(MainDepthSampler, (vec2(p) + 0.5) / InSize).r;
}

ivec2 centerOf(ivec2 cell, int size) {
    return cell * size + size / 2;
}

void main() {
    ivec2 p = ivec2(floor(texCoord * InSize));
    vec4 base = colorAt(p);
    fragColor = base;

    int size = int(VlownFog3.w + 0.5);
    if (size < 1) {
        return;
    }
    ivec2 cell = ivec2(floor(vec2(p) / float(size)));
    if (!anyNear(cell, size)) {
        return;
    }

    vec2 here = cellInfo(cell, size);
    ivec2 up = cell + ivec2(0, UP);
    ivec2 down = cell - ivec2(0, UP);
    ivec2 left = cell - ivec2(1, 0);
    ivec2 right = cell + ivec2(1, 0);

    if (here.x >= 0.5) {
        bool above = cellInfo(up, size).x >= 0.5;
        bool below = cellInfo(down, size).x >= 0.5;
        if (here.y < 1.5) {
            fragColor = vec4(!above ? PAL_HI : !below ? PAL_FS : PAL_F, 1.0);
        } else {
            fragColor = vec4(!below ? PAL_BS : PAL_B, 1.0);
        }
        return;
    }

    // Empty cell: outline when it touches a stick cell that is not behind something nearer.
    float zc = depthAt(centerOf(cell, size));
    ivec2 sides[4] = ivec2[4](up, down, left, right);
    for (int k = 0; k < 4; k++) {
        if (cellInfo(sides[k], size).x >= 0.5 && zc <= depthAt(centerOf(sides[k], size)) * 1.05 + 0.00002) {
            fragColor = vec4(PAL_OL, 1.0);
            return;
        }
    }

    // Left over key colour of a cell that is not a pixel: the world behind it is gone, so take the nearest world pixel.
    if (keyClass(base) > 0) {
        ivec2 dirs[8] = ivec2[8](ivec2(-1, 0), ivec2(1, 0), ivec2(0, 1), ivec2(0, -1), ivec2(-1, 1), ivec2(1, 1), ivec2(-1, -1), ivec2(1, -1));
        for (int d = 1; d <= 3; d++) {
            for (int k = 0; k < 8; k++) {
                vec4 c = colorAt(p + dirs[k] * size * d);
                if (keyClass(c) == 0) {
                    fragColor = c;
                    return;
                }
            }
        }
    }
}
