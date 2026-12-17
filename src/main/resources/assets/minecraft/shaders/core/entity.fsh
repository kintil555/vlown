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

// Snow on an entity, one texel of its texture at a time, so the flakes are as big as the pixels of the skin.
// Feet: a layer that climbs the legs, thickest at the ground and ragged at its top.
// Body: a thin scatter, most on faces that look up. The vanilla light is applied afterwards, so it shades like the skin.
vec3 vlownEntitySnow(vec3 rgb) {
    ivec2 texel = ivec2(floor(texCoord0 * vec2(textureSize(Sampler0, 0))));
    float up = smoothstep(-0.2, 0.9, vlownGeo.y);
    // Height above the ground in steps of one texel (1/16 block), so the edge follows the pixel grid.
    float h = floor((vlownGeo.x - vlownSnow.z) * 16.0) / 16.0;
    float reach = 0.10 + 0.50 * vlownSnow.x;
    float feet = vlownSnow.x > 0.0 ? clamp((reach - h) / 0.2 + 0.1, 0.0, 1.0) * min(1.0, vlownSnow.x * 4.0) : 0.0;
    float body = vlownSnow.y * (0.10 + 0.40 * up);
    bool covered = vlownSnowHash(texel, 1u) < feet || vlownSnowHash(texel, 2u) < body;
    if (!covered) {
        return rgb;
    }
    vec3 snow = vec3(0.94, 0.97, 1.0) * (0.93 + 0.07 * vlownSnowHash(texel, 3u));
    snow *= mix(vec3(0.84, 0.89, 0.97), vec3(1.0), up);
    if (vlownSnowHash(texel, 4u) > 0.92) {
        snow = min(snow * 1.06, vec3(1.0));
    }
    return snow;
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
