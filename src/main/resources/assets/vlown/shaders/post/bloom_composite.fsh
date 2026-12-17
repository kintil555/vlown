#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Screens the tight and the wide blur over the world. A surface well in front of the light source is not lit by it.
uniform sampler2D InSampler;
uniform sampler2D CoreSampler;
uniform sampler2D HaloSampler;
uniform sampler2D MainDepthSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

vec3 layer(sampler2D source, float dist) {
    vec4 s = texture(source, texCoord);
    if (s.a <= 0.0) {
        return vec3(0.0);
    }
    float sourceDist = 8.0 * (1.0 / s.a - 1.0);
    float inFront = smoothstep(1.0, 4.0, sourceDist - dist);
    // Fades out far away, where the fog takes over.
    float far = 1.0 - smoothstep(48.0, 128.0, sourceDist);
    return s.rgb * s.rgb * (1.0 - 0.85 * inFront) * far;
}

void main() {
    vec3 base = texture(InSampler, texCoord).rgb;
    float z = texture(MainDepthSampler, texCoord).r;
    float dist = z > 0.0 ? 0.05 / z : 100000.0;
    vec3 light = layer(CoreSampler, dist) * 0.9 + layer(HaloSampler, dist) * 2.2;
    vec3 glow = 1.0 - exp(-light * 2.0 * VlownCloudGrid.y);
    // Alpha 1 removes the bloom mark from the finished frame.
    fragColor = vec4(1.0 - (1.0 - base) * (1.0 - glow), 1.0);
}
