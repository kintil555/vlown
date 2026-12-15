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
layout(location = 7) flat in vec3 vSeed;

layout(location = 0) out vec4 fragColor;

float hash11(float x) {
    return fract(sin(x * 127.1) * 43758.5453);
}

float hash31(vec3 p) {
    return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453);
}

float vnoise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash31(i), hash31(i + vec3(1, 0, 0)), f.x), mix(hash31(i + vec3(0, 1, 0)), hash31(i + vec3(1, 1, 0)), f.x), f.y),
        mix(mix(hash31(i + vec3(0, 0, 1)), hash31(i + vec3(1, 0, 1)), f.x), mix(hash31(i + vec3(0, 1, 1)), hash31(i + vec3(1, 1, 1)), f.x), f.y),
        f.z);
}

// Cloud shape: smooth union of dome-like lobes (flat-ish rounded base, wide shoulders) with billow noise on top,
// so the surface is one connected mass of round puffs instead of separate balls.
vec3 dc[14];
vec3 dr[14];
float gR;
float gH;
float gSize;
float gVs;

float smax(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
    return mix(b, a, h) + k * h * (1.0 - h);
}

float billow(vec3 p) {
    return 1.0 - abs(2.0 * vnoise(p) - 1.0);
}

float cloudField(vec3 rel) {
    float f = -2.0;
    // The underside is not a flat plane: it rises and sinks in broad swells.
    vec3 body = rel;
    body.y += (vnoise(vec3(rel.x / (gSize * 1.6), rel.z / (gSize * 1.6), vSeed.x * 30.0)) - 0.5) * min(gH, gR * 0.6) * 0.35;
    for (int k = 0; k < 14; k++) {
        vec3 d = body - dc[k];
        d.y *= d.y < 0.0 ? 2.2 : 1.0;
        float v = 1.0 - length(d / dr[k]);
        f = k == 0 ? v : smax(f, v, 0.1);
    }
    if (f > -0.55) {
        float amp = mix(0.55, 1.0, clamp(rel.y / gH, 0.0, 1.0));
        vec3 sp = rel / gSize + vSeed * 40.0;
        // Domain warp: puffs get uneven sizes and lean, instead of evenly spaced round balls.
        float wv = vnoise(sp * 0.7 + 3.1) - 0.5;
        sp += vec3(wv, -wv * 0.7, wv * 0.5) * 2.2;
        // Fractal billows, large to small. An octave whose wavelength is below the cube size fades out, so the
        // cube grid does not alias it into speckle.
        float w2 = smoothstep(gVs * 1.5, gVs * 3.0, gSize / 2.1);
        float w3 = smoothstep(gVs * 1.5, gVs * 3.0, gSize / 4.4);
        float n = (billow(sp) - 0.55) * 0.34;
        n += (billow(sp * 2.1 + 5.0) - 0.55) * 0.22 * w2;
        if (f > -0.25) {
            n += (billow(sp * 4.4 + 9.0) - 0.55) * 0.1 * w3;
        }
        f += n * amp + 0.04;
        // Erosion: the thin outer skin frays into wisps with fine noise, deep inside nothing changes.
        if (f < 0.4) {
            f -= vnoise(sp * 8.0 + 13.0) * 0.22 * (1.0 - smoothstep(0.0, 0.4, f)) * w3;
        }
    }
    return f;
}

void main() {
    // Derivatives first, before any discard, so they stay defined. Used to snap the view ray to the pixel grid.
    vec3 worldDx = dFdx(vWorld);
    vec3 worldDy = dFdy(vWorld);
    float fog = 1.0f - linear_fog_value(vertexDistance, 0, FogCloudsEnd);
    if (VlownCloud.x < 0.5) {
        vec4 color = vertexColor;
        color.a *= fog;
        fragColor = color;
        return;
    }
    // Culling: fully fogged fragments cost nothing.
    if (fog <= 0.004) {
        discard;
    }

    // Pixel grid: every block of grid x grid framebuffer pixels casts one ray, through the centre of the block.
    vec3 rayPos = vWorld;
    float grid = VlownCloudGrid.x;
    if (grid > 1.5) {
        vec2 offset = (floor(gl_FragCoord.xy / grid) + 0.5) * grid - gl_FragCoord.xy;
        rayPos += worldDx * offset.x + worldDy * offset.y;
    }
    vec3 dir = normalize(rayPos);
    vec3 sd = vec3(abs(dir.x) < 1.0e-5 ? 1.0e-5 : dir.x, abs(dir.y) < 1.0e-5 ? 1.0e-5 : dir.y, abs(dir.z) < 1.0e-5 ? 1.0e-5 : dir.z);

    float R = vRadius.x;
    float H = vRadius.y;
    gR = R;
    gH = H;

    // Main body, three wide shoulders low down and two rounded caps on top. Offsets and radii are bounded so the
    // whole cloud stays inside the billboard bounds, and caps stay wide so there are no cones or spikes.
    // Round puffs stacked in three tiers: a wide ring at the base, a middle ring and a few on top. Puffs are nearly
    // spheres and the union is sharp, so the billows show with creases between them. Tall clouds stack the tiers
    // higher and tower; flat ones stay low.
    for (int k = 0; k < 14; k++) {
        float fk = float(k);
        float ang = hash11(vSeed.x * 91.7 + fk * 7.13) * 6.2831853;
        float u1 = hash11(vSeed.y * 53.1 + fk * 3.31);
        float u2 = hash11(vSeed.z * 17.3 + fk * 5.77);
        float u3 = hash11(vSeed.x * 33.3 + fk * 11.3);
        float reach = k < 6 ? 0.28 + 0.34 * u1 : (k < 11 ? 0.05 + 0.3 * u1 : 0.16 * u1);
        float pr = R * (k < 6 ? 0.26 + 0.16 * u2 : (k < 11 ? 0.24 + 0.14 * u2 : 0.17 + 0.1 * u2));
        float frac = k < 6 ? 0.0 : (k < 11 ? 0.42 : 0.78);
        float cy = max(pr * 0.45, (H - pr * 1.1) * (frac + 0.12 * u3));
        dc[k] = vec3(cos(ang) * R * reach, cy, sin(ang) * R * reach);
        dr[k] = vec3(pr, pr * (0.85 + 0.35 * u3), pr);
    }

    // Bounds: all domes grown by one cube. Inside them the ray walks the cube grid.
    float vs = max(VlownCloud.y, 0.25);
    gSize = max(R * 0.3, vs * 3.0);
    gVs = vs;
    vec3 rad = vec3(R * 1.6 + vs, H * 1.9 + vs, R * 1.6 + vs);
    vec3 oc = -vCenter / rad;
    vec3 rd = sd / rad;
    float a = dot(rd, rd);
    float b = dot(oc, rd);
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
    vec3 rel = vec3(0.0);
    bool found = false;
    // Culling: the walk can never be longer than the ray's span through the bounds.
    int maxSteps = int(min(220.0, ceil((tEnd - t0) / vs) * 2.0 + 4.0));
    for (int i = 0; i < maxSteps; i++) {
        vec3 cc = vOrigin + (cell + 0.5) * vs;
        rel = cc - vCenter;
        if (cloudField(rel) > 0.0) {
            found = true;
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
    // Cube face normal blended with the smooth field gradient, so the puffs read as round forms.
    float f0 = cloudField(rel);
    float ge = max(vs, 1.0);
    vec3 grad = vec3(cloudField(rel + vec3(ge, 0.0, 0.0)) - f0, cloudField(rel + vec3(0.0, ge, 0.0)) - f0, cloudField(rel + vec3(0.0, 0.0, ge)) - f0);
    vec3 smoothN = length(grad) > 1.0e-5 ? -normalize(grad) : vec3(0.0, 1.0, 0.0);
    n = normalize(n * 0.7 + smoothN * 0.3);
    // Creases between puffs: if the field a few blocks out along the normal is nearly inside the cloud, the point
    // sits in a cavity and gets the cool shadow of a painted cloud.
    float cavity = smoothstep(-0.32, -0.04, cloudField(rel + smoothN * max(gSize * 0.5, vs)));

    // Light, cut into smooth bands. Higher parts catch more light, the underside less.
    vec3 light = normalize(VlownSun.xyz);
    float day = VlownSun.w;
    float hh = clamp((rel.y) / max(H, 1.0), 0.0, 1.0);
    // Large soft patches of light and shade inside the mass, as on a real cumulus.
    float shadePatch = vnoise(rel / (gSize * 1.7) + vSeed * 9.0) - 0.5;
    float t = clamp(dot(n, light) * 0.5 + 0.5 + 0.2 * hh - 0.1 + shadePatch * 0.12 - cavity * 0.3, 0.0, 1.0);
    float bands = VlownCloud.w;
    float soft = VlownCloud.z;
    float scaled = t * bands;
    float base = floor(scaled);
    float level = (base + smoothstep(0.5 - soft, 0.5 + soft, scaled - base)) / bands;
    level = clamp(level * bands / (bands - 1.0), 0.0, 1.0);

    vec3 c0 = vec3(0.60, 0.71, 0.92);
    vec3 c1 = vec3(0.82, 0.89, 0.98);
    vec3 c2 = vec3(0.95, 0.97, 1.00);
    vec3 c3 = vec3(1.00, 0.99, 0.96);
    vec3 col = level < 0.3333 ? mix(c0, c1, level * 3.0) : level < 0.6667 ? mix(c1, c2, level * 3.0 - 1.0) : mix(c2, c3, level * 3.0 - 2.0);

    // Warm light near the horizon and a silver edge when the light is behind the cloud.
    float warm = smoothstep(0.4, 0.0, light.y) * day;
    col += vec3(0.28, 0.10, 0.0) * warm * smoothstep(0.45, 1.0, level);
    float edge = pow(1.0 - clamp(abs(dot(n, dir)), 0.0, 1.0), 3.0);
    float glare = pow(max(dot(dir, light), 0.0), 5.0);
    col += vec3(1.0, 0.97, 0.9) * edge * glare * 0.3 * day;

    col *= vertexColor.rgb;
    fragColor = vec4(col, clamp(vertexColor.a * 1.2, 0.0, 0.97) * fog);
}
