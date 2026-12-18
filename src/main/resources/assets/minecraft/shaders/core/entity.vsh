#version 330
#extension GL_ARB_separate_shader_objects : require

#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
#include <minecraft:light.glsl>
#endif
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler1;
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;

#ifdef PER_FACE_LIGHTING
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
#else
layout(location = 2) out vec4 vertexColor;
#endif

#ifndef EMISSIVE
layout(location = 4) out vec4 lightMapColor;
#endif

#ifndef NO_OVERLAY
layout(location = 5) out vec4 overlayColor;
#endif

layout(location = 6) out vec2 texCoord0;
// Vlown snow on entities: x = snow on the feet, y = snow on the body, z = height of the ground relative to the camera, w = 1 when set.
layout(location = 8) flat out vec4 vlownSnow;
// x = height of the vertex relative to the camera, y = world up part of the normal.
layout(location = 9) out vec2 vlownGeo;
// x = 1 when the player is drawn as a stickman, y = lagged head pitch in radians, z = 1 when the head pitch is sent.
layout(location = 10) flat out vec3 vlownHead;
#ifdef GLINT
layout(location = 7) out vec2 texCoordGlint;
#endif

void main() {
    // The renderer sends the snow of an entity in the model tint: alpha 192 + stickman flag (32) + lagged head pitch
    // (0..30, 31 = none), then the ground height (14 bits, red below 64) and the two amounts.
    vec4 col = Color;
    vlownSnow = vec4(0.0);
    vlownHead = vec3(0.0);
    ivec4 cb = ivec4(Color * 255.0 + 0.5);
    if (cb.a >= 192 && cb.a <= 254 && cb.r < 64) {
        int payload = cb.a - 192;
        int lag = payload & 31;
        vlownSnow = vec4(float(cb.b >> 4) / 15.0, float(cb.b & 15) / 15.0, float((cb.r << 8) | cb.g) / 128.0 - 64.0, 1.0);
        vlownHead = vec3(payload >= 32 ? 1.0 : 0.0, lag < 31 ? radians(float(lag) / 30.0 * 180.0 - 90.0) : 0.0, lag < 31 ? 1.0 : 0.0);
        col = vec4(1.0);
    }
    vlownGeo = vec2(Position.y, Normal.y);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);

#ifdef PER_FACE_LIGHTING
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, Normal);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-light, col);
    vertexPerFaceColorFront = minecraft_mix_light_separate(light, col);
#elif defined(NO_CARDINAL_LIGHTING)
    vertexColor = col;
#else
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, col);
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
    lightMapColor = sample_lightmap(Sampler2, UV2);
#endif

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif

    texCoord0 = UV0;

#ifdef APPLY_TEXTURE_MATRIX
    texCoord0 = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif

#ifdef GLINT
    texCoordGlint = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif
}
