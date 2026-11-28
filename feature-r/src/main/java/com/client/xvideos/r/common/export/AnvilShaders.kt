package com.client.xvideos.r.common.export

internal const val ANVIL_VERTEX_SHADER = """#version 300 es
in vec2 aPosition;
out vec2 vUv;
void main() {
    gl_Position = vec4(aPosition, 0.0, 1.0);
    vUv = aPosition * 0.5 + 0.5;
}
"""

internal const val ANVIL_FRAGMENT_SHADER = """#version 300 es
precision highp float;
uniform sampler2D uPrevious;
uniform sampler2D uCurrent;
uniform sampler2D uMotion;
uniform sampler2D uCorrection;
uniform vec2 uAspect;
uniform vec2 uLowSize;
uniform vec2 uGridScale;
uniform float uFraction;
uniform float uResidualScale;
uniform float uResidualBias;
uniform int uAlign;
in vec2 vUv;
out vec4 fragColor;

vec4 motion(vec2 uv) {
    return texture(uMotion, clamp(uv, 0.0, 1.0) * uGridScale);
}

float reliable(vec2 uv, vec2 disagreement) {
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) return 0.0;
    return 1.0 - smoothstep(1.0, 4.0, length(disagreement));
}

void main() {
    bool alignsPair = uAlign != 0;
    vec2 uv = vUv;
    if (alignsPair) {
        // The atlas stores two images side by side with row zero at the top for LiteRT.
        vec2 modelUv = vec2(fract(vUv.x * 2.0), vUv.y);
        vec2 sourceUv = (modelUv - 0.5) / uAspect + 0.5;
        uv = clamp(vec2(sourceUv.x, 1.0 - sourceUv.y), 0.0, 1.0);
    }

    vec4 initial = motion(uv);
    vec2 forward = motion(uv - uFraction * initial.xy / uLowSize).xy;
    vec2 backward = motion(uv - (1.0 - uFraction) * initial.zw / uLowSize).zw;
    vec2 beforeUv = uv - uFraction * forward / uLowSize;
    vec2 afterUv = uv - (1.0 - uFraction) * backward / uLowSize;
    float beforeTrust = reliable(beforeUv, forward + motion(beforeUv + forward / uLowSize).zw);
    float afterTrust = reliable(afterUv, backward + motion(afterUv + backward / uLowSize).xy);
    vec3 before = mix(texture(uPrevious, uv).rgb, texture(uPrevious, beforeUv).rgb, beforeTrust);
    vec3 after = mix(texture(uCurrent, uv).rgb, texture(uCurrent, afterUv).rgb, afterTrust);
    if (alignsPair) {
        fragColor = vec4(vUv.x < 0.5 ? before : after, 1.0);
        return;
    }

    // Occlusion and mismatched vectors make a blend produce two outlines. Prefer the
    // more reliable source there, and attenuate the neural correction in the same pixels.
    vec3 difference = abs(before - after);
    float agreement = 1.0 - smoothstep(0.07, 0.24, max(difference.r, max(difference.g, difference.b)));
    float trust = min(beforeTrust, afterTrust) * agreement;
    float beforeWeight = (1.0 - uFraction) * mix(0.4, 1.0, beforeTrust);
    float afterWeight = uFraction * mix(0.4, 1.0, afterTrust);
    vec3 nearest = beforeWeight >= afterWeight ? before : after;
    vec3 base = mix(nearest, mix(before, after, uFraction), trust);
    vec2 residualUv = (vec2(uv.x, 1.0 - uv.y) - 0.5) * uAspect + 0.5;
    vec3 correction = (texture(uCorrection, residualUv).rgb * 255.0 - uResidualBias) * uResidualScale;
    float strength = 4.0 * uFraction * (1.0 - uFraction);
    fragColor = vec4(clamp(base + correction * (strength * trust), 0.0, 1.0), 1.0);
}
"""
