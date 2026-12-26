package me.onvo.design.glass

/**
 * The lens of the glass, the same text for AGSL on Android and SkSL on the desktop. It reads the content
 * after the blur.
 *
 * The edge bends like a drop of water: nothing moves in the middle, and close to the rim the picture is
 * taken from further inside. Red and blue bend a little differently, as in real glass.
 */
internal const val GLASS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float margin;
uniform float4 radii;
uniform float band;
uniform float bend;
uniform float dispersion;
uniform float light;
uniform float limit;
uniform float lift;
uniform float saturation;
uniform float4 tint;

const float3 LUMA = float3(0.2126, 0.7152, 0.0722);

float3 toned(float3 color) {
    float3 rich = clamp(mix(float3(dot(color, LUMA)), color, saturation), 0.0, 1.0);
    float3 result;
    if (light > 0.5) {
        float darkness = dot(1.0 - rich, LUMA);
        result = 1.0 - (1.0 - rich) / (1.0 + darkness * (1.0 / limit - 1.0)) - lift;
    } else {
        // Squares are close to the light that the eye adds up, which is what contrast is measured in.
        result = rich / sqrt(1.0 + dot(rich * rich, LUMA) * (1.0 / (limit * limit) - 1.0)) + lift;
    }
    return mix(clamp(result, 0.0, 1.0), tint.rgb, tint.a);
}

half4 main(float2 at) {
    float2 middle = size * 0.5;
    float2 p = at - margin - middle;
    float2 side = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float radius = p.x < 0.0 ? (p.y < 0.0 ? radii.x : radii.w) : (p.y < 0.0 ? radii.y : radii.z);
    float2 q = abs(p) - middle + radius;
    float distance = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float edge = clamp(1.0 + distance / band, 0.0, 1.0);
    if (edge <= 0.0) {
        return half4(half3(toned(content.eval(at).rgb)), 1.0);
    }
    float2 normal = side * (min(q.x, q.y) > 0.0 ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
    float2 shift = normal * bend * (1.0 - sqrt(max(1.0 - edge * edge, 0.0)));
    float3 color = float3(
        content.eval(at - shift * (1.0 + dispersion)).r,
        content.eval(at - shift).g,
        content.eval(at - shift * (1.0 - dispersion)).b);
    float glow = edge * edge * edge;
    float facing = dot(normal, float2(-0.45, -0.89));
    float shine = glow * (0.10 * max(facing, 0.0) + 0.05 * max(-facing, 0.0)) - 0.05 * edge * edge * (1.0 - abs(facing));
    return half4(half3(clamp(toned(color) + shine, 0.0, 1.0)), 1.0);
}
"""
