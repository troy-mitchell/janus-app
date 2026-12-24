// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

/** The most pieces one group can have. The loops of the shader are unrolled up to it. */
internal const val MAX_PIECES = 6

/**
 * The glass, in one pass: the shapes and how they flow into one, the shadow around them, the bent
 * light at the rim, the veil that keeps text readable, the highlight and the glow of a touch.
 *
 * The body is a slab with a rounded edge. Seen from above, a ray enters it straight down. Where the
 * surface is flat it goes on straight down; at the edge the surface leans outward, Snell's law
 * turns the ray inward, and it meets the content further inside. So the rim shows a compressed,
 * at last mirrored picture of what is next to it, and the middle is undisturbed.
 *
 * `content` is what lies behind, blurred already, in the pixels of the output.
 */
internal const val GLASS_SHADER = """
uniform shader content;

uniform float4 box[$MAX_PIECES];    // center, half size
uniform float4 form[$MAX_PIECES];   // extent of the corner, its exponent
uniform float4 stain[$MAX_PIECES];  // color, amount
uniform float4 touch[$MAX_PIECES];  // where, reach, strength
uniform int count;
uniform float merge;     // how close two pieces flow into one
uniform float4 lens;     // width of the edge, its height, thickness below, dispersion
uniform float zoom;      // magnification of the middle
uniform float2 light;    // towards the light, length 1
uniform float4 rim;      // width, strength, volume, darkness of the edge
uniform float3 shade;    // offset down, softness, strength
uniform float4 veil;     // color, least amount
uniform float2 bound;    // brightness the result has to keep, and 1 for at least, 0 for at most, -1 for none
uniform float vivid;     // saturation

const float3 LUMA = float3(0.2126, 0.7152, 0.0722);

// Signed distance to a rectangle with continuous corners, and the direction away from it.
// A corner is a superellipse; its distance is a first order estimate, exact on the rim.
float3 piece(float2 p, float4 b, float2 f) {
    float2 v = p - b.xy;
    float2 side = float2(v.x < 0.0 ? -1.0 : 1.0, v.y < 0.0 ? -1.0 : 1.0);
    float2 q = abs(v) - b.zw + f.x;
    if (q.x <= 0.0 || q.y <= 0.0) {
        return q.x > q.y ? float3(q.x - f.x, side.x, 0.0) : float3(q.y - f.x, 0.0, side.y);
    }
    float top = max(q.x, q.y);
    float2 u = max(q / top, float2(0.0001));
    float2 w = pow(u, float2(f.y));
    float sum = w.x + w.y;
    float length_n = pow(sum, 1.0 / f.y);
    float2 g = w / u * (length_n / sum);
    float slope = length(g);
    return float3((top * length_n - f.x) / slope, side * g / slope);
}

// All pieces as one shape, and the stain at this point
float3 body(float2 p, out float4 color) {
    float3 all = piece(p, box[0], form[0].xy);
    color = stain[0];
    for (int i = 1; i < $MAX_PIECES; i++) {
        if (i < count) {
            float3 one = piece(p, box[i], form[i].xy);
            float near = max(merge - abs(all.x - one.x), 0.0) / merge;
            float part = one.x < all.x ? 1.0 - near * 0.5 : near * 0.5;
            float d = min(all.x, one.x) - near * near * merge * 0.25;
            all = float3(d, mix(all.yz, one.yz, part));
            color = mix(color, stain[i], part);
        }
    }
    return all;
}

half4 main(float2 p) {
    float4 color;
    float3 s = body(p, color);
    float cover = clamp(0.5 - s.x, 0.0, 1.0);

    float dark = 0.0;
    if (cover < 1.0 && shade.z > 0.0) {
        float4 unused;
        float away = max(body(p - float2(0.0, shade.x), unused).x + shade.y * 0.35, 0.0) / shade.y;
        float close = max(s.x, 0.0) / (shade.x * 0.5);
        dark = (shade.z * exp(-away * away) + shade.z * 0.35 * exp(-close * close)) * (1.0 - cover);
    }
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, dark);

    float depth = max(-s.x, 0.0);
    float2 out_ = s.yz / max(length(s.yz), 0.001);
    float u = 1.0 - clamp(depth / lens.x, 0.0, 1.0);

    float2 at = box[0].xy + (p - box[0].xy) / zoom;
    float3 c;
    if (u > 0.0) {
        // The profile is a superellipse of the fourth order: it leaves the flat middle without a
        // kink, which a circle would show as a corner in every line that passes under it
        float rest = max(1.0 - u * u * u * u, 0.0001);
        float z = sqrt(sqrt(rest));
        float lean = u * u * u * z / rest * lens.y / lens.x;  // tangent of the angle the ray comes in
        float inside = lean / sqrt(1.0 + lean * lean) / 1.5;  // sine of the angle it goes on
        float bent = inside / sqrt(1.0 - inside * inside);
        float turn = (lean - bent) / (1.0 + lean * bent);
        float2 shift = -out_ * turn * (lens.z + lens.y * z);
        c = float3(content.eval(at + shift * (1.0 - lens.w)).r,
                   content.eval(at + shift).g,
                   content.eval(at + shift * (1.0 + lens.w)).b);
    } else { c = content.eval(at).rgb; }
    c = clamp(mix(float3(dot(c, LUMA)), c, vivid), 0.0, 1.0);

    // Light gathers under the finger
    for (int i = 0; i < $MAX_PIECES; i++) {
        if (i < count && touch[i].w > 0.0) {
            float2 off = (p - touch[i].xy) / touch[i].z;
            c += (1.0 - c) * touch[i].w * exp(-dot(off, off));
        }
    }

    // The veil: as much of its color as readable text needs, and never less than its share.
    // GlassTone.kt has the same in Kotlin with the reason why it holds
    float need = veil.w;
    if (bound.y > 0.5) {
        float y = dot(c, LUMA);
        need = max(need, (bound.x - y) / max(1.0 - y, 0.001));
    } else if (bound.y > -0.5) {
        float y = dot(c * c, LUMA);
        float target = dot(veil.rgb * veil.rgb, LUMA);
        need = max(need, (y - bound.x) / max(y - target, 0.001));
    }
    c = mix(c, veil.rgb, clamp(need, 0.0, 1.0));
    c = mix(c, color.rgb, color.a);

    // The rounded edge catches light on the side that faces it and lets some out on the other
    float facing = dot(out_, light);
    c += u * u * rim.z * facing;
    c *= 1.0 - rim.w * u * u * u;
    float line = 1.0 - smoothstep(rim.x * 0.5, rim.x * 1.4, depth);
    float shine = rim.y * (0.18 + 0.82 * pow(abs(facing), 2.5) * (facing > 0.0 ? 1.0 : 0.62));
    c = mix(c, float3(1.0), line * shine);

    c = clamp(c, 0.0, 1.0);
    return half4(half3(c * cover), cover + dark);
}
"""
