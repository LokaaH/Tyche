#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>

layout(location = 0) in vec4 tint;
layout(location = 1) in vec2 fromCenter;
layout(location = 2) flat in vec2 halfSize;
layout(location = 3) flat in vec4 corners;
layout(location = 4) flat in float edge;

layout(location = 0) out vec4 fragColor;

// How much of a pixel a half-plane covers whose border is that far away; negative is inside.
float covered(float away) {
    return clamp(0.5 - away, 0.0, 1.0);
}

void main() {
    // The corner of this quarter: top left, top right, bottom right, bottom left.
    float radius = fromCenter.y < 0.0 ? (fromCenter.x < 0.0 ? corners.x : corners.y) : (fromCenter.x < 0.0 ? corners.w : corners.z);
    vec2 beyond = abs(fromCenter) - halfSize;
    vec2 bend = beyond + radius;
    // A corner without a radius stays sharp, but its shadow goes around it.
    bool bent = bend.x > 0.0 && bend.y > 0.0 && (radius > 0.0 || edge < 0.0);
    float away = bent ? length(bend) - radius : max(beyond.x, beyond.y);

    float strength;
    if (edge < 0.0) {
        // A shadow: it starts to fade a little inside the box's edge and is gone where its reach is over, with no visible end to either.
        strength = 1.0 - smoothstep(edge * 0.3, -edge, away);
    } else if (edge > 0.0) {
        // An outline is what lies between two borders.
        strength = covered(away - edge * 0.5) - covered(away + edge * 0.5);
    } else if (corners == vec4(0.0)) {
        // The exact share of the pixel that a plain box covers.
        vec2 share = clamp(0.5 - beyond, vec2(0.0), min(halfSize * 2.0, vec2(1.0)));
        strength = share.x * share.y;
    } else {
        strength = covered(away);
    }

    vec4 color = vec4(tint.rgb, tint.a * strength) * ColorModulator;
    if (color.a <= 0.0) discard;
    fragColor = color;
}
