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
layout(location = 10) in vec3 vlownRel;

#include <vlown:water.glsl>
#include <vlown:groundfog.glsl>
#include <vlown:bloom.glsl>
#include <vlown:glow.glsl>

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
        color = vlownWater(color, texel, vertexColor.rgb, vlownType, vlownData, vlownLocal, vlownWorld, vlownLight.rgb);
    }
    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif

    #ifndef OIT_ALPHA_ONLY
    // Glowing details of dim blocks stay visible in the dark, so there is something to bloom.
    // A painted texture replaces the built-in glow of its block.
    int glowEntry = vlownGlowFind(texCoord0);
    bool glowPainted = glowEntry >= 0 && vlownGlowPainted(glowEntry, texCoord0, texel.rgb);
    if (glowEntry >= 0 ? glowPainted && vlownGlowDark(glowEntry)
            : !vlownFaint(vlownType) && vlownSoftGlows(vlownType, texel.rgb)) {
        color.rgb = max(color.rgb, texel.rgb * 0.85);
    }
    float vlownEmitter = glowEntry >= 0 ? (glowPainted ? 1.0 : 0.0) : (vlownGlows(vlownType, texel.rgb) ? 1.0 : 0.0);
    color.rgb = vlownGroundFog(color.rgb, vlownRel, vlownEmitter);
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
    #ifndef OIT_ACCUMULATE
    // Bloom finds its sources by alpha. Cutout textures (leaves, seagrass) have soft mipmapped edges whose alpha falls
    // into the reserved values, so opaque cutout pixels are reset to 1. Translucent layers keep their alpha.
    #ifdef ALPHA_CUTOUT
    if (ALPHA_CUTOUT >= 0.5) {
        fragColor.a = 1.0;
    }
    #endif
    bool vlownMarked = false;
    if (glowEntry >= 0) {
        float glowAlpha = glowPainted ? vlownGlowAlpha(glowEntry, length(vlownRel)) : 0.0;
        if (glowAlpha > 0.0) {
            fragColor.a = glowAlpha;
            vlownMarked = true;
        }
    } else if (vlownGlows(vlownType, texel.rgb)) {
        fragColor.a = vlownFaint(vlownType) ? VLOWN_BLOOM_FAINT_ALPHA : VLOWN_BLOOM_ALPHA;
        vlownMarked = true;
    }
    // Any other pixel must not carry a bloom mark by accident (mipmapped or filtered texture alpha at grazing angles).
    if (!vlownMarked) {
        fragColor.a = vlownUnmarkedAlpha(fragColor.a);
    }
    #endif
    #endif
}
