#version 330
// Modified by Vlown from Sodium's block_layer_opaque shader (Polyform Shield 1.0.0, CaffeineMC).
#extension GL_ARB_separate_shader_objects : require

#include <sodium:globals.glsl>
#include <sodium:fog.glsl>
#include <sodium:chunk_vertex.glsl>
#include <minecraft:globals.glsl>
#include <vlown:sway.glsl>

// Vlown: low byte = face type and settings, next byte = face data.
layout(location = 4) in uint a_Vlown;
layout(location = 4) flat out uint vlownType;
layout(location = 5) flat out uint vlownData;
layout(location = 6) out vec2 vlownWorld;
layout(location = 7) out vec4 vlownLight;
layout(location = 8) out vec3 vlownTint;
layout(location = 9) out vec3 vlownRel;

layout(location = 0) out vec4 v_Color;
layout(location = 1) out vec2 v_TexCoord;
layout(location = 2) out vec2 v_FragDistance;
layout(location = 3) out float v_fadeFactor;

uniform isamplerBuffer u_SectionTimeInfo;

#ifdef VULKAN
layout(push_constant) uniform PC {
    vec3 u_RegionOffset;
    int u_CurrentTime;
    uint u_RegionID;
};
#else
uniform vec3 u_RegionOffset;
uniform int u_CurrentTime;
uniform uint u_RegionID;
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D u_LightTex; // The light map texture sampler
#endif

uvec3 _get_relative_chunk_coord(uint pos) {
    // Packing scheme is defined by LocalSectionIndex
    return uvec3(pos) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u);
}

vec3 _get_draw_translation(uint pos) {
    return _get_relative_chunk_coord(pos) * vec3(16.0);
}

void main() {
    _vert_init();

    // Transform the chunk-local vertex position into world model space
    vec3 translation = u_RegionOffset + _get_draw_translation(_draw_id);
    vec3 position = (_vert_position + translation) - u_CameraOffset;

    // Vlown: rebuild the integer section origin, then wrap it like the vanilla path does.
    // Sodium truncates the camera position towards zero, vanilla floors it.
    ivec3 sodiumCamera = CameraBlockPos + ivec3(round(-CameraOffset - u_CameraOffset));
    ivec3 origin = sodiumCamera + ivec3(round(translation));
    vec3 world = _vert_position + vec3(origin & ivec3(1023));
    vlownType = a_Vlown & 0xFFu;
    vlownData = (a_Vlown >> 8u) & 0xFFu;
    vlownWorld = world.xz;
    vlownTint = _vert_color.rgb;
    if ((vlownType & 3u) == 1u) {
        position += vlownSway(world, vlownType, vlownData, vec3(float((a_Vlown >> 24u) & 0xFu) / 15.0, float((a_Vlown >> 16u) & 0xFFu) / 255.0, float((a_Vlown >> 28u) & 0xFu) / 15.0));
    }

    vlownRel = position;
    v_FragDistance = getFragDistance(position);

    int chunkId = int(_draw_id);
    int chunkFade = texelFetch(u_SectionTimeInfo, int((u_RegionID * 256u) + uint(chunkId))).r;
    float fade = clamp(float(u_CurrentTime - chunkFade) * u_FadePeriodInv, 0.0, 1.0);
    v_fadeFactor = (chunkFade < 0) ? 1.0 : fade;

    // Transform the vertex position into model-view-projection space
    gl_Position = u_ProjectionMatrix * u_ModelViewMatrix * vec4(position, 1.0);

    // Add the light color to the vertex color, and pass the texture coordinates to the fragment shader
#ifndef OIT_ALPHA_ONLY
    vlownLight = texture(u_LightTex, _vert_tex_light_coord);
    v_Color = _vert_color * vlownLight;
#else
    vlownLight = vec4(1.0);
    v_Color = _vert_color;
#endif

    v_TexCoord = (_vert_tex_diffuse_coord_bias * u_TexCoordShrink) + _vert_tex_diffuse_coord; // FMA for precision
}
