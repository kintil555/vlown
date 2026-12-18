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

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

float vlownSnowHash(ivec2 p, uint salt) {
    uint h = uint(p.x) * 374761393u + uint(p.y) * 668265263u + salt * 2246822519u;
    h = (h ^ (h >> 13)) * 1274126177u;
    h ^= h >> 16;
    return float(h & 0xFFFFFFu) / 16777216.0;
}

// Smooth value noise over the texture, so snow forms clumps of several texels instead of single dots.
float vlownSnowNoise(ivec2 p, int size, uint salt) {
    vec2 q = (vec2(p) + 0.5) / float(size);
    ivec2 i = ivec2(floor(q));
    vec2 f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    float a = vlownSnowHash(i, salt);
    float b = vlownSnowHash(i + ivec2(1, 0), salt);
    float c = vlownSnowHash(i + ivec2(0, 1), salt);
    float d = vlownSnowHash(i + ivec2(1, 1), salt);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// Smooth value noise over the texture, about three texels per cell, so snow gathers in clumps instead of single dots.
float vlownSnowClump(ivec2 texel, uint salt) {
    vec2 p = vec2(texel) / 3.0;
    ivec2 i = ivec2(floor(p));
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(vlownSnowHash(i, salt), vlownSnowHash(i + ivec2(1, 0), salt), f.x),
               mix(vlownSnowHash(i + ivec2(0, 1), salt), vlownSnowHash(i + ivec2(1, 1), salt), f.x), f.y);
}

// Snow and frost on an entity, one texel of its texture at a time. Caps lie on the faces that look up, boots climb
// from the ground with a ragged edge, and each clump has a darker rim, so it reads as a layer with some thickness.
vec3 vlownEntitySnow(vec3 rgb) {
    ivec2 texel = ivec2(floor(texCoord0 * vec2(textureSize(Sampler0, 0))));
    float up = smoothstep(0.1, 0.8, vlownGeo.y);
    // Height above the ground in steps of one texel (1/16 block), so the edge follows the pixel grid.
    float h = floor((vlownGeo.x - vlownSnow.z) * 16.0) / 16.0;
    float noise = vlownSnowClump(texel, 1u) * 0.85 + vlownSnowHash(texel, 2u) * 0.15;

    // How far above the threshold a texel is: positive is snow, the size says how deep inside the clump it lies.
    float cap = vlownSnow.y * mix(0.34, 1.05, up) - noise;
    float reach = 0.08 + 0.45 * vlownSnow.x + (vlownSnowClump(texel, 3u) - 0.5) * 0.22;
    float boots = vlownSnow.x > 0.0 ? (reach - h) * 2.5 * min(1.0, vlownSnow.x * 2.0) : -1.0;
    float depth = max(cap, boots);
    if (depth <= 0.0) {
        // Frost on the skin around the clumps: a cold blue-green cast that keeps the texture.
        float frost = clamp(1.0 + depth * 5.0, 0.0, 1.0) * max(vlownSnow.x, vlownSnow.y);
        float light = dot(rgb, vec3(0.3, 0.6, 0.1));
        return mix(rgb, light * vec3(0.72, 1.05, 1.15) + vec3(0.04, 0.07, 0.09), 0.55 * frost);
    }

    // Four tones, shadows leaning blue-green and highlights nearly white. The dither only softens the tone borders.
    float tone = min(depth * 7.0, 2.0) + up + (vlownSnowClump(texel, 4u) - 0.5) * 1.2;
    tone += (float((texel.x + texel.y * 2) & 3) / 4.0 - 0.375) * 0.3;
    if (tone < 0.8) {
        return vec3(0.51, 0.67, 0.72);
    }
    if (tone < 1.6) {
        return vec3(0.68, 0.81, 0.85);
    }
    if (tone < 2.5) {
        return vec3(0.83, 0.91, 0.93);
    }
    return vec3(0.94, 0.98, 0.98);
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
