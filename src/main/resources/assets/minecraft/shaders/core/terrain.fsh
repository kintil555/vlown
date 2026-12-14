#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:texture_sampling.glsl>
#include <minecraft:oit.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif

uniform sampler2D Sampler0;
#ifdef IMPROVED_FOG
uniform sampler2D SkySampler;
#ifdef CLOUDS_IN_FOG
uniform sampler2D CloudsSampler;
uniform sampler2D CloudsDepthSampler;
#endif
#endif

#ifdef CHECK_WATER_MASK
uniform sampler2D WaterMaskSampler;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in float chunkVisibility;

// Vlown
layout(location = 5) flat in uint vlownType;
layout(location = 6) flat in uint vlownData;
layout(location = 7) in vec2 vlownLocal;
layout(location = 8) in vec2 vlownWorld;
layout(location = 9) in vec4 vlownLight;

float vlownBayer2(vec2 p) {
    p = floor(p);
    return fract(p.x * 0.5 + p.y * p.y * 0.75);
}

// 4x4 Bayer threshold in (0, 1).
float vlownBayer4(vec2 p) {
    return vlownBayer2(p * 0.5) * 0.25 + vlownBayer2(p) + 0.03125;
}

float vlownNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec4 h = fract(sin(vec4(
        dot(i, vec2(127.1, 311.7)),
        dot(i + vec2(1.0, 0.0), vec2(127.1, 311.7)),
        dot(i + vec2(0.0, 1.0), vec2(127.1, 311.7)),
        dot(i + vec2(1.0, 1.0), vec2(127.1, 311.7)))) * 43758.5453);
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y);
}

// Distance to the nearest solid block touching this face.
float vlownShoreDistance(vec2 p, uint mask) {
    float d = 10.0;
    if ((mask & 1u) != 0u) d = min(d, p.y);
    if ((mask & 2u) != 0u) d = min(d, 1.0 - p.y);
    if ((mask & 4u) != 0u) d = min(d, p.x);
    if ((mask & 8u) != 0u) d = min(d, 1.0 - p.x);
    if ((mask & 16u) != 0u) d = min(d, length(p));
    if ((mask & 32u) != 0u) d = min(d, length(p - vec2(1.0, 0.0)));
    if ((mask & 64u) != 0u) d = min(d, length(p - vec2(0.0, 1.0)));
    if ((mask & 128u) != 0u) d = min(d, length(p - vec2(1.0)));
    return d;
}

vec4 vlownWater(vec4 color, vec4 texel) {
    uint type = vlownType & 3u;
    float size = float(((vlownType >> 2u) & 7u) + 1u);
    float cells = 32.0 / size;
    float time = GameTime * 1200.0;
    // Snap to the dither grid so every effect is crisp pixel art.
    vec2 world = (floor(vlownWorld * cells) + 0.5) / cells;
    vec2 local = clamp(vlownLocal + (world - vlownWorld), 0.0, 1.0);
    float threshold = vlownBayer4(vlownWorld * cells);

    if (type == 2u) {
        float shade = floor(dot(texel.rgb, vec3(0.299, 0.587, 0.114)) * 4.0 + threshold) / 4.0;
        color.rgb = vertexColor.rgb * (0.55 + 0.55 * shade);
        color.a = max(color.a, 0.74);
    }

    if ((vlownType & 128u) != 0u) {
        float wave = dot(world, vec2(0.8, 0.6)) * 0.42 - time * 0.11 + vlownNoise(world * 0.35) * 1.6;
        float tri = abs(fract(wave) - 0.5) * 2.0;
        float band = smoothstep(0.6, 1.0, tri) * 0.8;
        color.rgb += vlownLight.rgb * 0.16 * step(threshold, band);
    }

    if (vlownData != 0u) {
        float widths[4] = float[4](0.65, 0.85, 1.05, 1.25);
        float d = vlownShoreDistance(local, vlownData) / widths[(vlownType >> 5u) & 3u];
        d += (vlownNoise(world * 3.0 + time * 0.45) - 0.5) * 0.06;
        float foam = step(d, 0.13);
        // Inner rings: thinner, with longer dashes, the further from the shore.
        vec3 centers = vec3(0.25, 0.42, 0.60);
        vec3 halves = vec3(0.045, 0.030, 0.018);
        vec3 frequencies = vec3(5.0, 3.0, 1.7);
        vec3 cuts = vec3(0.42, 0.46, 0.50);
        vec3 strengths = vec3(0.92, 0.78, 0.62);
        for (int k = 0; k < 3; k++) {
            float center = centers[k] + sin(time * 1.4 - float(k) * 1.2) * 0.018;
            float dash = vlownNoise(world * frequencies[k] + vec2(time * 0.18, -time * 0.13) * float(k + 1));
            if (abs(d - center) < halves[k] && dash > cuts[k]) {
                foam = max(foam, step(threshold, strengths[k]));
            }
        }
        vec3 foamColor = vec3(0.88, 0.94, 0.95) * vlownLight.rgb;
        color = mix(color, vec4(foamColor, 0.94), foam);
    }
    return color;
}

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

const float ENVIRONMENTAL_BACKGROUND_BLEND_START = 0.9;

#ifdef IMPROVED_FOG
vec3 sampleBackgroundColor(ivec2 pixelCoords) {
    vec3 skyColor = texelFetch(SkySampler, pixelCoords, 0).rgb;
    #ifdef CLOUDS_IN_FOG
    vec4 cloudColor = texelFetch(CloudsSampler, pixelCoords, 0);
    float cloudDepth = texelFetch(CloudsDepthSampler, pixelCoords, 0).r;
    float cloudsBehind = step(cloudDepth, gl_FragCoord.z);
    return mix(skyColor, cloudColor.rgb / (cloudColor.a > 0.0 ? cloudColor.a : 1.0), cloudColor.a * cloudsBehind);
    #else
    return skyColor;
    #endif
}
#endif

#ifndef OIT_ALPHA_ONLY
vec4 calculateFinalColor(vec4 color) {
    float environmentalValue = linear_fog_value(sphericalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd);
    float renderDistanceValue = linear_fog_value(cylindricalVertexDistance, FogRenderDistanceStart, FogRenderDistanceEnd);

    float environmentalBackgroundValue = smoothstep(ENVIRONMENTAL_BACKGROUND_BLEND_START, 1.0, environmentalValue);

    float fogValue = max(environmentalValue, renderDistanceValue);

    float backgroundFogValue = max(environmentalBackgroundValue, renderDistanceValue);

    if (backgroundFogValue > 0.0 || chunkVisibility < 1.0) {
        #ifdef IMPROVED_FOG
        vec3 backgroundColor = sampleBackgroundColor(ivec2(gl_FragCoord.xy));
        vec3 targetColor = mix(FogColor.rgb, backgroundColor, backgroundFogValue);
        #else
        vec3 backgroundColor = FogColor.rgb;
        vec3 targetColor = backgroundColor;
        #endif
        vec3 foggedColor = mix(color.rgb, targetColor, fogValue);
        vec3 foggedFadedColor = mix(backgroundColor, foggedColor, chunkVisibility);
        color = vec4(foggedFadedColor, color.a);
    } else {
        color.rgb = mix(color.rgb, FogColor.rgb, fogValue);
    }
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    return color;
}
#endif

void main() {
    vec4 texel = UseRgss == 1 ? sampleRGSS(Sampler0, texCoord0, 1.0f / TextureSize) : sampleNearest(Sampler0, texCoord0, 1.0f / TextureSize);
    vec4 color = texel * vertexColor;
    if ((vlownType & 3u) >= 2u) {
        color = vlownWater(color, texel);
    }
    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif

    #ifdef CHECK_WATER_MASK
    float waterMaskDepth = texelFetch(WaterMaskSampler, ivec2(gl_FragCoord.xy), 0).r;
    if (gl_FragCoord.z <= waterMaskDepth) {
        discard;
    }
    #endif

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
