#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>

const int FLAG_MASK_DIR = 7;
const int FLAG_INSIDE_FACE = 1 << 4;
const int FLAG_USE_TOP_COLOR = 1 << 5;
const int FLAG_EXTRA_Z = 1 << 6;
const int FLAG_EXTRA_X = 1 << 7;

layout(std140) uniform CloudInfo {
    vec4 CloudColor;
    vec3 CloudOffset;
    vec3 CellSize;
};

uniform isamplerBuffer CloudFaces;

layout(location = 0) out float vertexDistance;
layout(location = 1) out vec4 vertexColor;
// Vlown ghibli clouds. All positions are relative to the camera, world axes.
layout(location = 2) out vec3 vWorld;
layout(location = 3) flat out vec3 vCenter;
layout(location = 4) flat out vec3 vRadius;
layout(location = 5) flat out float vBottom;
layout(location = 6) flat out vec3 vOrigin;
layout(location = 7) flat out vec3 vSeed;

/*
// vertex function below should generate vec3s matching the indices in this array, but using less constants
const vec3[] vertices = vec3[](
    // Bottom face
    vec3(1, 0, 0),
    vec3(1, 0, 1),
    vec3(0, 0, 1),
    vec3(0, 0, 0),
    // Top face
    vec3(0, 1, 0),
    vec3(0, 1, 1),
    vec3(1, 1, 1),
    vec3(1, 1, 0),
    // North face
    vec3(0, 0, 0),
    vec3(0, 1, 0),
    vec3(1, 1, 0),
    vec3(1, 0, 0),
    // South face
    vec3(1, 0, 1),
    vec3(1, 1, 1),
    vec3(0, 1, 1),
    vec3(0, 0, 1),
    // West face
    vec3(0, 0, 1),
    vec3(0, 1, 1),
    vec3(0, 1, 0),
    vec3(0, 0, 0),
    // East face
    vec3(1, 0, 0),
    vec3(1, 1, 0),
    vec3(1, 1, 1),
    vec3(1, 0, 1)
);
*/

const int packedX = 0xF03CC3;
const int packedY = 0x6666F0;
const int packedZ = 0xC3F066;

vec3 vertex(int index) {
    vec3 pos = vec3(0);
    pos.x = float((packedX >> index) & 1);
    pos.y = float((packedY >> index) & 1);
    pos.z = float((packedZ >> index) & 1);
    return pos;
}

const vec4[] faceColors = vec4[](
    // Bottom face
    vec4(0.7, 0.7, 0.7, 1.0),
    // Top face
    vec4(1.0, 1.0, 1.0, 1.0),
    // North face
    vec4(0.8, 0.8, 0.8, 1.0),
    // South face
    vec4(0.8, 0.8, 0.8, 1.0),
    // West face
    vec4(0.9, 0.9, 0.9, 1.0),
    // East face
    vec4(0.9, 0.9, 0.9, 1.0)
);

float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    int quadVertex = gl_VertexIndex % 4;
    int index = (gl_VertexIndex / 4) * 3;

    int cellX = texelFetch(CloudFaces, index).r;
    int cellZ = texelFetch(CloudFaces, index + 1).r;
    int dirAndFlags = texelFetch(CloudFaces, index + 2).r;
    int direction = dirAndFlags & FLAG_MASK_DIR;
    bool isInsideFace = (dirAndFlags & FLAG_INSIDE_FACE) == FLAG_INSIDE_FACE;
    bool useTopColor = (dirAndFlags & FLAG_USE_TOP_COLOR) == FLAG_USE_TOP_COLOR;
    cellX = (cellX << 1) | ((dirAndFlags & FLAG_EXTRA_X) >> 7);
    cellZ = (cellZ << 1) | ((dirAndFlags & FLAG_EXTRA_Z) >> 6);

    vWorld = vec3(0.0);
    vCenter = vec3(0.0);
    vRadius = vec3(1.0);
    vBottom = 0.0;
    vOrigin = vec3(0.0);
    vSeed = vec3(0.0);

    if (VlownCloud.x < 0.5) {
        vec3 faceVertex = vertex((direction * 4) + (isInsideFace ? 3 - quadVertex : quadVertex));
        vec3 pos = (faceVertex * CellSize) + (vec3(cellX, 0, cellZ) * CellSize) + CloudOffset;
        gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

        vertexDistance = fog_spherical_distance(pos);
        vertexColor = (useTopColor ? faceColors[1] : faceColors[direction]) * CloudColor;
        return;
    }

    // Every cell gets one face that faces the camera (bottom, or top from above). That face is replaced by a
    // camera facing billboard; the fragment shader ray casts a flat-bottomed dome inside it. Other faces are dropped.
    bool above = CloudOffset.y + CellSize.y < 0.0;
    bool keep = !isInsideFace && ((direction == 0 && (!above || useTopColor)) || (direction == 1 && above && !useTopColor));
    if (!keep) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vertexDistance = 0.0;
        vertexColor = vec4(0.0);
        return;
    }

    // Vanilla cells only say where clouds may be. A few of them start a whole cloud of their own.
    vec2 key = vec2(mod(VlownCloudCell.x + float(cellX), 256.0), mod(VlownCloudCell.y + float(cellZ), 256.0));
    float h1 = hash21(key);
    float h2 = hash21(key + 17.3);
    float h3 = hash21(key + 91.7);
    float h4 = hash21(key + 53.1);
    if (h4 > VlownCloudCell.z) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vertexDistance = 0.0;
        vertexColor = vec4(0.0);
        return;
    }

    float R = mix(20.0, 52.0, h3 * h3) * VlownCloudCell.w;
    float h5 = hash21(key + 7.7);
    // Very different silhouettes: flat spreads, round puffs and tall towers, at different altitudes.
    // About one cloud in eight is a big tower of stacked billows; the rest are low, wide cumulus.
    float tower = smoothstep(0.86, 0.9, h2);
    R *= mix(1.0, 1.2, tower);
    float H = R * mix(mix(0.42, 0.8, h5), mix(1.15, 1.6, h1), tower);
    float bottom = CloudOffset.y + h5 * h5 * 60.0;
    vec2 cxz = (vec2(cellX, cellZ) + 0.5) * CellSize.xz + CloudOffset.xz + (vec2(h1, h2) - 0.5) * 8.0;
    vec3 center = vec3(cxz.x, bottom, cxz.y);
    vec3 radius = vec3(R, H, R);

    // Bounding sphere of all domes plus one cube, with a perspective margin.
    float cube = max(VlownCloud.y, 0.25);
    vec3 bc = center + vec3(0.0, H * 0.7, 0.0);
    float bound = length(vec2(R * 1.6 + cube, H * 0.85 + cube)) * 1.1 + 0.3;

    // Culling 1: past the cloud fog end everything is invisible.
    float dist = fog_spherical_distance(bc);
    if (dist - bound > FogCloudsEnd) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vertexDistance = 0.0;
        vertexColor = vec4(0.0);
        return;
    }

    vec3 right = vec3(ModelViewMat[0][0], ModelViewMat[1][0], ModelViewMat[2][0]);
    vec3 up = vec3(ModelViewMat[0][1], ModelViewMat[1][1], ModelViewMat[2][1]);

    // Culling 2: frustum test of the bounding sphere in clip space. Skipped when the camera is close, where the
    // perspective maths of a sphere breaks down.
    mat4 viewProj = ProjMat * ModelViewMat;
    vec4 c0 = viewProj * vec4(bc, 1.0);
    if (c0.w < -bound) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vertexDistance = 0.0;
        vertexColor = vec4(0.0);
        return;
    }
    if (c0.w > bound) {
        float rx = abs((viewProj * vec4(bc + right * bound, 1.0)).x - c0.x);
        float ry2 = abs((viewProj * vec4(bc + up * bound, 1.0)).y - c0.y);
        if (c0.x - rx > c0.w || c0.x + rx < -c0.w || c0.y - ry2 > c0.w || c0.y + ry2 < -c0.w) {
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
            vertexDistance = 0.0;
            vertexColor = vec4(0.0);
            return;
        }
    }

    vec2 corner = quadVertex == 0 ? vec2(-1.0, -1.0) : quadVertex == 1 ? vec2(1.0, -1.0) : quadVertex == 2 ? vec2(1.0, 1.0) : vec2(-1.0, 1.0);
    vec3 pos = bc + (right * corner.x + up * corner.y) * bound;

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    vertexDistance = dist;
    vertexColor = CloudColor;
    vWorld = pos;
    vCenter = center;
    vRadius = radius;
    vBottom = bottom;
    vOrigin = vec3(CloudOffset.x, bottom, CloudOffset.z);
    vSeed = vec3(h1, h2, h3);
}
