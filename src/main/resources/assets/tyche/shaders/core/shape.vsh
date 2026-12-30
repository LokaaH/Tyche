#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Everything but the position is in screen pixels. See Shape.java for what each stands for.
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in float LineWidth;

layout(location = 0) out vec4 tint;
layout(location = 1) out vec2 fromCenter;
layout(location = 2) flat out vec2 halfSize;
layout(location = 3) flat out vec4 corners;
layout(location = 4) flat out float edge;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    tint = Color;
    fromCenter = UV0;
    corners = vec4(UV1, UV2) / 16.0;
    edge = LineWidth;
    // The corner lies this far outside the box. See margin in Shape.java.
    vec2 size = abs(UV0) - (edge < 0.0 ? -edge : edge * 0.5 + 0.5);
    halfSize = Position.z < 0.0 ? vec2(size.x, -Position.z) : vec2(Position.z, size.y);
}
