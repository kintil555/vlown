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
layout(location = 6) flat in vec3 vOrigin;

layout(location = 0) out vec4 fragColor;

void main() {
    float fog = 1.0f - linear_fog_value(vertexDistance, 0, FogCloudsEnd);
    if (VlownCloud.x < 0.5) {
        vec4 color = vertexColor;
        color.a *= fog;
        fragColor = color;
        return;
    }

    // Culling 3: fully fogged fragments cost nothing.
    if (fog <= 0.004) {
        discard;
    }

    vec3 dir = normalize(vWorld);
    vec3 sd = vec3(abs(dir.x) < 1.0e-5 ? 1.0e-5 : dir.x, abs(dir.y) < 1.0e-5 ? 1.0e-5 : dir.y, abs(dir.z) < 1.0e-5 ? 1.0e-5 : dir.z);

    // Bounds: the dome grown by one cube. Inside it the ray walks the cube grid.
    float vs = max(VlownCloud.y, 0.25);
    vec3 rad = vRadius + vs;
    vec3 oc = -vCenter / rad;
    vec3 dr = sd / rad;
    float a = dot(dr, dr);
    float b = dot(oc, dr);
    float c = dot(oc, oc) - 1.0;
    float disc = b * b - a * c;
    if (disc < 0.0) {
        discard;
    }
    float root = sqrt(disc);
    float t0 = max((-b - root) / a, 0.0);
    float tEnd = (-b + root) / a;
    if (tEnd <= t0) {
        discard;
    }

    vec3 stepDir = vec3(sd.x > 0.0 ? 1.0 : -1.0, sd.y > 0.0 ? 1.0 : -1.0, sd.z > 0.0 ? 1.0 : -1.0);
    vec3 p = sd * (t0 + 1.0e-3);
    vec3 cell = floor((p - vOrigin) / vs);
    vec3 tDelta = vs / abs(sd);
    vec3 tMax = ((cell + max(stepDir, 0.0)) * vs + vOrigin) / sd;
    vec3 n = vec3(0.0);
    vec3 hitCenter = vec3(0.0);
    bool found = false;
    // Culling 4: the walk can never be longer than the ray's span through the bounds.
    int maxSteps = int(min(96.0, ceil((tEnd - t0) / (vs * 0.5)) + 3.0));
    for (int i = 0; i < maxSteps; i++) {
        vec3 cc = vOrigin + (cell + 0.5) * vs;
        vec3 q = (cc - vCenter) / vRadius;
        if (cell.y >= 0.0 && dot(q, q) < 1.0) {
            found = true;
            hitCenter = cc;
            break;
        }
        float tn = min(tMax.x, min(tMax.y, tMax.z));
        if (tn > tEnd) {
            break;
        }
        if (tMax.x <= tMax.y && tMax.x <= tMax.z) {
            cell.x += stepDir.x;
            tMax.x += tDelta.x;
            n = vec3(-stepDir.x, 0.0, 0.0);
        } else if (tMax.y <= tMax.z) {
            cell.y += stepDir.y;
            tMax.y += tDelta.y;
            n = vec3(0.0, -stepDir.y, 0.0);
        } else {
            cell.z += stepDir.z;
            tMax.z += tDelta.z;
            n = vec3(0.0, 0.0, -stepDir.z);
        }
    }
    if (!found) {
        discard;
    }
    if (n == vec3(0.0)) {
        n = vec3(0.0, -stepDir.y, 0.0);
    }
    // Cube faces, leaning a little towards the dome's normal so the whole cloud still reads as one round mass.
    vec3 dome = normalize((hitCenter - vCenter) / (vRadius * vRadius) + vec3(0.0, 1.0e-4, 0.0));
    n = normalize(n * 0.7 + dome * 0.3);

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
