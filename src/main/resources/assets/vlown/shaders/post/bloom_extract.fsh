#version 330
#extension GL_ARB_separate_shader_objects : require

#include <vlown:bloom.glsl>

// Keeps only the marked texels, at half the size of the screen: each output texel is the 2 x 2 block of source texels below it. rgb = colour (square root, for precision in the dim tail of the blur),
// a = nearness of the source, 1 / (1 + distance / 8). Depth is reversed with the near plane at 0.05.
uniform sampler2D InSampler;
uniform sampler2D MainDepthSampler;

// Wide = 1 for the source of the halo, where the radius of painted glow applies.
layout(std140) uniform ExtractConfig {
    float Wide;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 size = textureSize(InSampler, 0);
    vec3 sum = vec3(0.0);
    float near = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 p = clamp(ivec2(gl_FragCoord.xy) * 2 + ivec2(i & 1, i >> 1), ivec2(0), size - 1);
        vec4 c = texelFetch(InSampler, p, 0);
        float z = texelFetch(MainDepthSampler, p, 0).r;
        float weight = abs(c.a - VLOWN_BLOOM_ALPHA) < 0.5 / 255.0 ? 1.0
                : (abs(c.a - VLOWN_BLOOM_FAINT_ALPHA) < 0.5 / 255.0 ? 0.12 : 0.0);
        // Painted glow: level 4 is as bright as the built-in bloom, 8 twice as bright.
        int code = int(c.a * 255.0 + 0.5);
        if (code >= 208 && code <= 239) {
            int k = code - 208;
            weight = float((k & 7) + 1) / 4.0;
            if (Wide > 0.5) {
                int radius = k >> 3;
                weight *= radius == 0 ? 0.25 : radius == 1 ? 0.6 : radius == 2 ? 1.0 : 1.6;
            }
        }
        if (z > 0.0 && weight > 0.0) {
            sum += c.rgb * c.rgb * weight * 0.5;
            near = max(near, 1.0 / (1.0 + 0.05 / z / 8.0));
        }
    }
    fragColor = vec4(sqrt(sum / 4.0), near);
}
