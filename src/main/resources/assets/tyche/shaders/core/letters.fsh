#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec4 tint;
// The place in the texture, in texels, and the letter's own part of it. Around that are other letters.
layout(location = 1) in vec2 texel;
layout(location = 2) flat in ivec2 first;
layout(location = 3) flat in ivec2 end;

layout(location = 0) out vec4 fragColor;

void main() {
    // The area of the texture that lies under this pixel, at least a texel wide so that enlarged letters stay smooth.
    vec2 across = clamp(abs(dFdx(texel)) + abs(dFdy(texel)), 1.0, 3.0);
    vec2 low = max(texel - across * 0.5, vec2(first));
    vec2 high = min(texel + across * 0.5, vec2(end));

    // Each texel counts for the share of it that lies in that area.
    vec4 sum = vec4(0.0);
    ivec2 start = ivec2(floor(low));
    for (int row = 0; row < 4; row++) {
        int y = start.y + row;
        float tall = min(high.y, float(y + 1)) - max(low.y, float(y));
        if (tall <= 0.0) continue;
        for (int column = 0; column < 4; column++) {
            int x = start.x + column;
            float wide = min(high.x, float(x + 1)) - max(low.x, float(x));
            if (wide <= 0.0) continue;
            vec4 found = texelFetch(Sampler0, ivec2(x, y), 0);
#ifndef COLORED
            found = vec4(1.0, 1.0, 1.0, found.r);
#endif
            sum += vec4(found.rgb * found.a, found.a) * wide * tall;
        }
    }
    if (sum.a <= 0.0) discard;
    vec3 rgb = sum.rgb / sum.a;
    float ink = sum.a / (across.x * across.y);
#ifndef COLORED
    // Thin strokes would look too faint, light ones on dark above all, so half-covered pixels count for a little more.
    ink = pow(ink, WEIGHT);
#endif
    fragColor = vec4(rgb * tint.rgb, ink * tint.a) * ColorModulator;
}
