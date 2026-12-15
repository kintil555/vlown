#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>

layout(location = 0) in float vertexDistance;
layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec3 vWorld;
layout(location = 3) flat in vec3 vCenter;
layout(location = 4) flat in vec3 vRadius;
layout(location = 5) flat in float vBottom;

layout(location = 0) out vec4 fragColor;

void main() {
    float fog = 1.0f - linear_fog_value(vertexDistance, 0, FogCloudsEnd);
    if (VlownCloud.x < 0.5) {
        vec4 color = vertexColor;
        color.a *= fog;
        fragColor = color;
        return;
    }

    // Pixel size: the ray is cast through the centre of a block of screen pixels.
    float px = max(VlownCloud.y, 1.0);
    vec2 fc = gl_FragCoord.xy;
    vec2 snapped = (floor(fc / px) + 0.5) * px;
    vec2 d = snapped - fc;
    vec3 point = vWorld + dFdx(vWorld) * d.x + dFdy(vWorld) * d.y;
    vec3 dir = normalize(point);

    // Ellipsoid centred on the bottom plane, cut flat there.
    vec3 oc = -vCenter / vRadius;
    vec3 dr = dir / vRadius;
    float a = dot(dr, dr);
    float b = dot(oc, dr);
    float c = dot(oc, oc) - 1.0;
    float disc = b * b - a * c;
    if (disc < 0.0) {
        discard;
    }
    float root = sqrt(disc);
    float tEnter = (-b - root) / a;
    float tExit = (-b + root) / a;
    bool plane = false;
    if (abs(dir.y) > 1.0e-4) {
        float tp = vBottom / dir.y;
        if (dir.y > 0.0) {
            if (tp > tEnter) {
                tEnter = tp;
                plane = true;
            }
        } else {
            tExit = min(tExit, tp);
        }
    } else if (vBottom > 0.0) {
        discard;
    }
    if (tEnter < 0.0 || tEnter > tExit) {
        discard;
    }

    vec3 hit = dir * tEnter;
    vec3 n = plane ? vec3(0.0, -1.0, 0.0) : normalize((hit - vCenter) / (vRadius * vRadius));

    // Light: half lambert plus a little sky light, cut into smooth bands.
    vec3 light = normalize(VlownSun.xyz);
    float day = VlownSun.w;
    float lit = dot(n, light) * 0.5 + 0.5;
    float sky = n.y * 0.5 + 0.5;
    float t = clamp(lit * 0.82 + sky * 0.18, 0.0, 1.0);
    float bands = VlownCloud.w;
    float soft = VlownCloud.z;
    float scaled = t * bands;
    float base = floor(scaled);
    float level = (base + smoothstep(0.5 - soft, 0.5 + soft, scaled - base)) / bands;
    level = clamp(level * bands / (bands - 1.0), 0.0, 1.0);

    vec3 shadow = vec3(0.60, 0.68, 0.87);
    vec3 mid = vec3(0.88, 0.92, 0.98);
    vec3 high = vec3(1.0, 0.985, 0.95);
    vec3 col = level < 0.5 ? mix(shadow, mid, level * 2.0) : mix(mid, high, level * 2.0 - 1.0);

    // Warm light near the horizon and a silver edge when the light is behind the cloud.
    float warm = smoothstep(0.4, 0.0, light.y) * day;
    col += vec3(0.28, 0.10, 0.0) * warm * smoothstep(0.45, 1.0, level);
    float edge = pow(1.0 - clamp(abs(dot(n, dir)), 0.0, 1.0), 3.0);
    float glare = pow(max(dot(dir, light), 0.0), 5.0);
    col += vec3(1.0, 0.92, 0.78) * edge * glare * 0.55 * day;

    col *= vertexColor.rgb;
    float alpha = vertexColor.a * 1.15;
    alpha = clamp(alpha, 0.0, 0.97) * mix(0.8, 1.0, smoothstep(0.0, 0.3, abs(dot(n, dir))));
    fragColor = vec4(col, alpha * fog);
}
