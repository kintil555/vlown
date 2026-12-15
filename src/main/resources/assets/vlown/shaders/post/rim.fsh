#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Rim light as a post effect, driven by the depth buffer. Depth is reversed (1 at the camera, 0 at the far plane), and
// on a flat surface it is a linear function of the screen position. So the second difference of the depth across a
// pixel is zero on every plane and only large where the depth jumps: the outer silhouette of an object in front of
// something further away. Only the nearer side of such a jump is lit, so inner corners and flat ground stay clean.
// The rim is not a white line: it brightens the colour the pixel already has (texture, biome tint, light), blended
// in part so the surface shows through, and it fades out with the distance to the camera.
uniform sampler2D InSampler;
uniform sampler2D MainDepthSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float depthAt(vec2 uv) {
    return texture(MainDepthSampler, uv).r;
}

void main() {
    vec4 base = texture(InSampler, texCoord);
    fragColor = base;

    float strength = VlownFog2.z;
    float zc = depthAt(texCoord);
    // No rim on the sky or beyond the far plane.
    if (strength <= 0.0 || zc < 0.00005) {
        return;
    }
    // Eye distance, with the near plane at 0.05 and a far plane much further than the fade below.
    float dist = 0.05 / zc;
    float fade = 1.0 - smoothstep(24.0, 128.0, dist);
    if (fade <= 0.0) {
        return;
    }

    // Line thickness in pixels from the Width setting (VlownFog2.w runs 0.02 .. 0.12).
    float thickness = mix(1.0, 3.0, clamp((VlownFog2.w - 0.02) / 0.10, 0.0, 1.0));
    vec2 o = thickness / vec2(textureSize(InSampler, 0));
    float zl = depthAt(texCoord - vec2(o.x, 0.0));
    float zr = depthAt(texCoord + vec2(o.x, 0.0));
    float zu = depthAt(texCoord - vec2(0.0, o.y));
    float zd = depthAt(texCoord + vec2(0.0, o.y));

    // Positive where this pixel is nearer than the average of its two neighbours along an axis, relative to its own depth.
    float jump = max((zc - zl) + (zc - zr), (zc - zu) + (zc - zd)) / zc;
    float edge = smoothstep(0.03, 0.2, jump);
    if (edge <= 0.0) {
        return;
    }

    float alpha = edge * fade * clamp(strength * 1.2, 0.0, 0.9);
    float peak = max(base.r, max(base.g, base.b));
    vec3 hue = base.rgb / max(peak, 0.02);
    // Brighter version of the same colour. The lift scales with the pixel's own brightness, so caves keep dark rims.
    vec3 lifted = min(base.rgb * 2.2 + hue * 0.1 * smoothstep(0.0, 0.2, peak), vec3(1.0));
    fragColor = vec4(mix(base.rgb, lifted, alpha), base.a);
}
