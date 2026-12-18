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

// Snow on an entity, one texel of its texture at a time. Like a frozen mob: solid caps on top, clumps on the sides,
// ragged boots, a darker rim around every clump and frost on the skin next to it.
vec3 vlownEntitySnow(vec3 rgb) {
    ivec2 texel = ivec2(floor(texCoord0 * vec2(textureSize(Sampler0, 0))));
    float up = smoothstep(-0.2, 0.9, vlownGeo.y);
    float clump = vlownSnowNoise(texel, 3, 1u) * 0.8 + vlownSnowHash(texel, 2u) * 0.2;

    // How far inside the snow this texel is; above 0 it is covered.
    float body = vlownSnow.y > 0.0 ? vlownSnow.y * mix(0.36, 1.0, up * up) - clump : -1.0;
    float feet = -1.0;
    if (vlownSnow.x > 0.0) {
        // Height above the ground in steps of one texel (1/16 block), so the edge follows the pixel grid.
        float h = floor((vlownGeo.x - vlownSnow.z) * 16.0) / 16.0;
        float reach = (0.10 + 0.34 * vlownSnow.x) * min(1.0, vlownSnow.x * 4.0);
        feet = (reach + (clump - 0.5) * 0.3 - h) * 3.0;
    }
    float depth = max(body, feet);

    if (depth <= 0.0) {
        // Frost creeping out from the edge of a clump.
        return depth > -0.14 ? mix(rgb, rgb * vec3(0.75, 0.95, 1.0) + vec3(0.10, 0.17, 0.19), 0.6) : rgb;
    }

    // Ramp from a cool blue shadow to a slightly warm highlight; no pure white.
    vec3 ramp[5] = vec3[5](vec3(0.47, 0.64, 0.71), vec3(0.62, 0.77, 0.82), vec3(0.75, 0.87, 0.89),
            vec3(0.86, 0.94, 0.94), vec3(0.95, 0.98, 0.96));
    float tone = 1.2 + 1.5 * up + 1.6 * (vlownSnowNoise(texel, 2, 3u) - 0.4);
    // The rim of a clump is darker, which gives the snow some thickness.
    if (depth < 0.08) {
        tone -= 1.4;
    }
    // Dither only where two tones meet.
    float dither = ((texel.x + texel.y) & 1) == 0 ? 0.35 : 0.65;
    int index = clamp(int(floor(tone + dither)), 0, 4);
    return ramp[index];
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
