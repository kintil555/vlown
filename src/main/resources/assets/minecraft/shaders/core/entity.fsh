#version 330
#extension GL_ARB_separate_shader_objects : require

#ifdef GLINT
#include <minecraft:globals.glsl>
#endif
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

#ifdef DISSOLVE
uniform sampler2D DissolveMaskSampler;
#endif

#ifdef GLINT
uniform sampler2D GlintSampler;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
layout(location = 2) in vec4 vertexPerFaceColorBack;
layout(location = 3) in vec4 vertexPerFaceColorFront;
#else
layout(location = 2) in vec4 vertexColor;
#endif

#ifndef EMISSIVE
layout(location = 4) in vec4 lightMapColor;
#endif

#ifndef NO_OVERLAY
layout(location = 5) in vec4 overlayColor;
#endif

layout(location = 6) in vec2 texCoord0;
#ifdef GLINT
layout(location = 7) in vec2 texCoordGlint;
#endif

layout(location = 8) flat in vec4 vlownSnow;
layout(location = 9) in vec2 vlownGeo;
layout(location = 10) flat in vec3 vlownHead;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

float vlownSnowHash(ivec2 p, uint salt) {
    uint h = uint(p.x) * 374761393u + uint(p.y) * 668265263u + salt * 2246822519u;
    h = (h ^ (h >> 13)) * 1274126177u;
    h ^= h >> 16;
    return float(h & 0xFFFFFFu) / 16777216.0;
}

// Smooth value noise over the texture; size is the cell size in texels per axis, so clumps can be stretched into streaks.
float vlownSnowNoise(ivec2 p, vec2 size, uint salt) {
    vec2 q = (vec2(p) + 0.5) / size;
    ivec2 i = ivec2(floor(q));
    vec2 f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    float a = vlownSnowHash(i, salt);
    float b = vlownSnowHash(i + ivec2(1, 0), salt);
    float c = vlownSnowHash(i + ivec2(0, 1), salt);
    float d = vlownSnowHash(i + ivec2(1, 1), salt);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

const float VLOWN_BAYER[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);

// Ordered dither threshold (0..1) for a texel; 4x4 Bayer matrix, stable because it follows the texture, not the screen.
float vlownBayer(ivec2 p) {
    return (VLOWN_BAYER[((p.y & 3) << 2) | (p.x & 3)] + 0.5) / 16.0;
}

// The face of a cube laid out like a Minecraft skin box (w, h, d in s) that holds the texel r, counted from the
// origin of the box. 0 top, 1 bottom, 2 west, 3 front, 4 east, 5 back. local = texel inside that face, size = its size.
bool vlownCubeFace(ivec2 r, ivec3 s, out int face, out ivec2 local, out ivec2 size) {
    int w = s.x;
    int h = s.y;
    int d = s.z;
    face = 0;
    local = ivec2(0);
    size = ivec2(1);
    if (r.x < 0 || r.y < 0 || r.x >= 2 * (d + w) || r.y >= d + h) {
        return false;
    }
    if (r.y < d) {
        if (r.x >= d && r.x < d + w) {
            face = 0;
            local = ivec2(r.x - d, r.y);
            size = ivec2(w, d);
            return true;
        }
        if (r.x >= d + w && r.x < d + 2 * w) {
            face = 1;
            local = ivec2(r.x - d - w, r.y);
            size = ivec2(w, d);
            return true;
        }
        return false;
    }
    int y = r.y - d;
    if (r.x < d) {
        face = 2;
        local = ivec2(r.x, y);
        size = ivec2(d, h);
    } else if (r.x < d + w) {
        face = 3;
        local = ivec2(r.x - d, y);
        size = ivec2(w, h);
    } else if (r.x < 2 * d + w) {
        face = 4;
        local = ivec2(r.x - d - w, y);
        size = ivec2(d, h);
    } else {
        face = 5;
        local = ivec2(r.x - 2 * d - w, y);
        size = ivec2(w, h);
    }
    return true;
}

// Stickman sprite. The cubes of the thin player model (Stickman.java): origin u, v and part (0 head, 1 spine and bars,
// 2 right limbs, 3 left limbs), and the size w, h, d of each.
const ivec3 VLOWN_STICK_A[8] = ivec3[8](ivec3(0, 0, 0), ivec3(16, 16, 1), ivec3(24, 16, 1), ivec3(24, 22, 1),
        ivec3(0, 16, 2), ivec3(8, 16, 2), ivec3(0, 32, 3), ivec3(8, 32, 3));
const ivec3 VLOWN_STICK_B[8] = ivec3[8](ivec3(8, 8, 8), ivec3(2, 12, 2), ivec3(12, 2, 2), ivec3(6, 2, 2),
        ivec3(2, 12, 2), ivec3(2, 12, 2), ivec3(2, 12, 2), ivec3(2, 12, 2));
// Ink ramp of the sprite, dark outline to light edge, with the warm hue shifted a little cooler in the shadows.
const vec3 VLOWN_STICK_RAMP[5] = vec3[5](vec3(0.157, 0.078, 0.039), vec3(0.549, 0.243, 0.071), vec3(0.839, 0.392, 0.055),
        vec3(0.933, 0.478, 0.110), vec3(1.0, 0.698, 0.353));

// Colour of this texel of the stickman model, or alpha 0 where the texel is cut away. The head is a cube with its
// corners cut off, an outline ring, a dithered ramp and two eyes; the limbs are two-tone sticks with a dark hand or foot.
vec4 vlownStickman(ivec2 t) {
    int part = -1;
    int face = 0;
    ivec2 lc = ivec2(0);
    ivec2 sz = ivec2(1);
    for (int i = 0; i < 8; i++) {
        if (vlownCubeFace(t - VLOWN_STICK_A[i].xy, VLOWN_STICK_B[i], face, lc, sz)) {
            part = VLOWN_STICK_A[i].z;
            break;
        }
    }
    if (part < 0) {
        return vec4(0.0);
    }
    if (part == 0) {
        vec2 ac = abs(vec2(lc) + 0.5 - vec2(sz) * 0.5);
        // Superellipse of power 3 (rounded square): only the corner texels of every face fall outside.
        if (pow(ac.x * ac.x * ac.x + ac.y * ac.y * ac.y, 1.0 / 3.0) > 4.05) {
            return vec4(0.0);
        }
        bool ring = lc.x == 0 || lc.y == 0 || lc.x == sz.x - 1 || lc.y == sz.y - 1;
        bool eye = face == 3 && (lc.x == 2 || lc.x == 5) && (lc.y == 3 || lc.y == 4);
        if (ring || eye) {
            return vec4(VLOWN_STICK_RAMP[0], 1.0);
        }
        float bias[6] = float[6](1.2, -1.6, -0.2, 0.0, -0.6, -0.9);
        float tone = 3.0 + ((3.5 - float(lc.x)) + (3.5 - float(lc.y))) * 0.16 + bias[face];
        int idx = clamp(int(floor(tone + vlownBayer(t))), 1, 4);
        return vec4(VLOWN_STICK_RAMP[idx], 1.0);
    }
    int level = part == 3 ? 2 : 3;
    int faceBias[6] = int[6](1, -4, 0, 0, -1, -1);
    level += faceBias[face];
    bool side = face >= 2;
    // Shade the far column of a stick and the far row of a bar, so two texels still read as round.
    if (side && sz.x <= 2 && lc.x == sz.x - 1) {
        level -= 1;
    }
    if (side && sz.y <= 2 && lc.y == sz.y - 1) {
        level -= 1;
    }
    // Dark dot at the end of every arm and leg: hand and foot.
    if (side && part >= 2 && lc.y == sz.y - 1) {
        level = 0;
    }
    return vec4(VLOWN_STICK_RAMP[clamp(level, 0, 4)], 1.0);
}

// Snow on an entity, one texel of its texture at a time. Two layers: fresh powder (white, soft blue shadow) on top
// and on the outer clumps, and old snow that melted, dripped down and froze again (hard, blue ice) on the sides, low
// down and in vertical drip streaks. A darker rim around every clump gives thickness, frost creeps onto the skin.
vec3 vlownEntitySnow(vec3 rgb) {
    ivec2 texel = ivec2(floor(texCoord0 * vec2(textureSize(Sampler0, 0))));
    // Surfaces of the head use the normal the head had a moment ago (the pitch lags behind), worked out from the face
    // of the head cube the texel sits on, so snow does not jump over a face that has just turned up.
    float upSource = vlownGeo.y;
    if (vlownHead.z > 0.5 && texel.y < 16 && texel.x < 64 && textureSize(Sampler0, 0) == ivec2(64)) {
        int hFace;
        ivec2 hLocal;
        ivec2 hSize;
        if (vlownCubeFace(ivec2(texel.x >= 32 ? texel.x - 32 : texel.x, texel.y), ivec3(8, 8, 8), hFace, hLocal, hSize)) {
            float ny = hFace == 0 ? -1.0 : (hFace == 1 ? 1.0 : 0.0);
            float nz = hFace == 3 ? -1.0 : (hFace == 5 ? 1.0 : 0.0);
            upSource = -ny * cos(vlownHead.y) + nz * sin(vlownHead.y);
        }
    }
    float up = smoothstep(-0.2, 0.9, upSource);
    float clump = vlownSnowNoise(texel, vec2(3.0), 1u) * 0.8 + vlownSnowHash(texel, 2u) * 0.2;

    // How far inside the snow this texel is; above 0 it is covered.
    float body = vlownSnow.y > 0.0 ? vlownSnow.y * mix(0.36, 1.0, up * up) - clump : -1.0;
    float feet = -1.0;
    float low = 0.0;
    if (vlownSnow.x > 0.0) {
        // Height above the ground in steps of one texel (1/16 block), so the edge follows the pixel grid.
        float h = floor((vlownGeo.x - vlownSnow.z) * 16.0) / 16.0;
        float reach = (0.10 + 0.34 * vlownSnow.x) * min(1.0, vlownSnow.x * 4.0);
        feet = (reach + (clump - 0.5) * 0.3 - h) * 3.0;
        // Snow near the ground is trampled and refrozen.
        low = 1.0 - smoothstep(0.0, 0.28, h);
    }
    float depth = max(body, feet);

    if (depth <= 0.0) {
        // Frost creeping out from the edge of a clump, bluer next to old ice.
        return depth > -0.14 ? mix(rgb, rgb * vec3(0.72, 0.93, 1.0) + vec3(0.08, 0.16, 0.21), 0.6) : rgb;
    }

    // Second layer: a thicker, brighter coat on top of the first with its own dark rim, and the shadow it throws on
    // the first layer just next to it. This is what gives the snow depth.
    float depth2 = depth - (0.22 + 0.30 * vlownSnowNoise(texel, vec2(5.0), 11u));
    bool top2 = depth2 > 0.0;
    // Vertical drip streaks: noise stretched along the texture's v axis.
    float drip = vlownSnowNoise(texel, vec2(1.5, 5.0), 5u);
    float blotch = vlownSnowNoise(texel, vec2(4.0), 7u);
    // 0 = fresh powder, 1 = refrozen ice. More ice on the sides, low down, in streaks and deeper inside the clump.
    float ice = (1.0 - up) * 0.5 + low * 0.45 + smoothstep(0.55, 0.9, drip) * 0.55 + (blotch - 0.5) * 0.3
            + smoothstep(0.25, 0.9, depth) * 0.15 - (top2 ? 0.4 : 0.0) + (!top2 && depth2 > -0.14 ? 0.3 : 0.0);

    vec3 powder[4] = vec3[4](vec3(0.70, 0.80, 0.88), vec3(0.84, 0.91, 0.96), vec3(0.94, 0.97, 0.99), vec3(1.0, 1.0, 1.0));
    vec3 hard[4] = vec3[4](vec3(0.22, 0.42, 0.64), vec3(0.36, 0.60, 0.82), vec3(0.52, 0.76, 0.93), vec3(0.74, 0.90, 1.0));

    float tone = 1.0 + 1.6 * up + 1.8 * (vlownSnowNoise(texel, vec2(2.0), 3u) - 0.4);
    // The rim of a clump is darker, which gives the snow some thickness.
    if (depth < 0.08) {
        tone -= 1.4;
    }
    if (top2) {
        tone += 1.0;
        if (depth2 < 0.06) {
            tone -= 1.3;
        }
    } else if (depth2 > -0.14) {
        tone -= 0.8;
    }
    // Dither only where two tones (or powder and ice) meet.
    float dither = ((texel.x + texel.y) & 1) == 0 ? 0.35 : 0.65;
    int index = clamp(int(floor(tone + dither)), 0, 3);
    bool frozen = ice + (dither - 0.5) * 0.25 > 0.62;
    vec3 col = frozen ? hard[index] : powder[index];
    // Glints on the ice.
    if (frozen && vlownSnowHash(texel, 9u) > 0.965) {
        col = mix(col, vec3(0.9, 0.97, 1.0), 0.7);
    }
    return col;
}

vec4 calculateFinalColor(vec4 color) {
    #ifndef NO_OVERLAY
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    #endif

    #ifndef EMISSIVE
    color *= lightMapColor;
    #endif

    #ifdef GLINT
    vec4 glintColor = GlintAlpha * texture(GlintSampler, texCoordGlint);
    // Matches BlendFuntion.GLINT
    color.rgb += glintColor.rgb * glintColor.rgb;
    #endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);

    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    return color;
}

void main() {
    vec4 color = texture(Sampler0, texCoord0);

    // Player drawn as a stickman: the sprite colours replace the skin.
    if (vlownHead.x > 0.5) {
        vec4 stick = vlownStickman(ivec2(floor(texCoord0 * 64.0)));
        if (stick.a < 0.5) {
            discard;
        }
        color = stick;
    }

    #ifdef OIT_ADDITIVE
    color.a = min(0.99, color.a);
    #endif

    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif

    if (vlownSnow.w > 0.5 && color.a > 0.5) {
        color.rgb = vlownEntitySnow(color.rgb);
    }

    #ifdef PER_FACE_LIGHTING
    vec4 faceVertexColor = gl_FrontFacing ? vertexPerFaceColorFront : vertexPerFaceColorBack;
    #else
    vec4 faceVertexColor = vertexColor;
    #endif

    #ifdef DISSOLVE
    if (faceVertexColor.a < texture(DissolveMaskSampler, texCoord0).a) {
        discard;
    }
    // The dissolve effect entirely replaces translucency
    faceVertexColor.a = 1.0;
    #endif

    color *= faceVertexColor * ColorModulator;

    #ifdef GLINT
    color.a = max(color.a, GlintAlpha);
    #endif

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
