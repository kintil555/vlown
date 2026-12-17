#version 330
#extension GL_ARB_separate_shader_objects : require

// One direction of a Gaussian blur. Spread is the tap distance in pixels at 1080p.
uniform sampler2D InSampler;

layout(std140) uniform BlurConfig {
    vec2 Dir;
    float Spread;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(InSampler, 0));
    vec2 offset = Dir * Spread * (size.y / 1080.0) / size;
    vec3 sum = vec3(0.0);
    float total = 0.0;
    float near = 0.0;
    for (int i = -6; i <= 6; i++) {
        float w = exp(-float(i * i) / 18.0);
        vec4 s = texture(InSampler, texCoord + offset * float(i));
        sum += s.rgb * s.rgb * w;
        total += w;
        if (max(s.r, max(s.g, s.b)) > 0.0) {
            near = max(near, s.a);
        }
    }
    fragColor = vec4(sqrt(sum / total), near);
}
