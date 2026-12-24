// SPDX-License-Identifier: GPL-3.0-only
// The ring: a Moebius band of thick glass that glows from inside. One frame follows one ray for each
// pixel, of one wavelength, through the glass; the page adds the frames up.
precision highp float;
precision highp int;

uniform vec2 res;
uniform int frame;
/** The stars behind the glass, three units wide as the canvas is. */
uniform sampler2D behind;
out vec4 o;

const float PI = 3.14159265;

uint state;

float rnd() {
    state = state * 747796405u + 2891336453u;
    uint w = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return float((w >> 22u) ^ w) / 4294967296.0;
}

mat2 rot(float a) {
    float c = cos(a), n = sin(a);
    return mat2(c, -n, n, c);
}

float roundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - r;
}

// From the canvas to the ring, which lies flat there with a radius of .56. stars.js and mark.py have the same
vec3 toRing(vec3 p) {
    vec3 q = p / 1.07 + vec3(.02, -.02, 0.);
    q.xy *= rot(-.5);
    q.yz *= rot(-.80);
    return q;
}

// Distance to the glass. The band turns by half on its way round; the twist makes it a little longer than
// the plain distance would say
float map(vec3 p) {
    vec3 q = toRing(p);
    vec2 c = vec2(length(q.xz) - .56, q.y);
    c *= rot(atan(q.z, q.x) * .5 + .35);
    return roundedBox(c, vec2(.065, .31), .06) * .62;
}

vec3 normalAt(vec3 p) {
    vec2 e = vec2(.0012, -.0012);
    return normalize(
        e.xyy * map(p + e.xyy) + e.yyx * map(p + e.yyx) + e.yxy * map(p + e.yxy) + e.xxx * map(p + e.xxx));
}

// The light in the glass, from the future (0, cool) to the past (1, warm)
vec3 glow(float w) {
    w = clamp(w, 0., 1.);
    vec3 a = vec3(.03, .20, 1.15), b = vec3(.42, .14, 1.10), c = vec3(1.30, .13, .52), d = vec3(1.75, .62, .13);
    return w < .35 ? mix(a, b, w / .35) : w < .66 ? mix(b, c, (w - .35) / .31) : mix(c, d, (w - .66) / .34);
}

float warmth(vec3 p) {
    vec3 q = toRing(p);
    return .5 + .5 * cos(atan(q.z, q.x) - PI * .86);
}

vec3 linear(vec3 c) { return pow(c, vec3(2.2)); }

// The sky behind: deep blue, a trace of warm light below and of cool light above, and the stars
vec3 sky(vec2 p) {
    float v = clamp(p.y * .5 + .5, -.25, 1.25);
    vec3 c = mix(linear(vec3(.022, .028, .065)), linear(vec3(.075, .10, .215)), smoothstep(-.05, 1.1, v));
    vec2 a = p - vec2(-.35, -.25), b = p - vec2(.4, .3);
    c += vec3(.012, .003, .010) * exp(-dot(a, a) * 2.) + vec3(.002, .006, .030) * exp(-dot(b, b) * 1.8);
    vec2 h = p / 1.018;
    if (max(abs(h.x), abs(h.y)) < 1.5) c += texture(behind, h / 3. + .5).rgb;
    return c;
}

// A lamp with soft edges in the direction [n], as seen in the direction [d]
float lamp(vec3 d, vec3 n, vec2 size, float soft) {
    vec3 u = normalize(cross(n, abs(n.y) > .9 ? vec3(1, 0, 0) : vec3(0, 1, 0))), v = cross(u, n);
    float t = dot(d, n);
    if (t <= 0.) return 0.;
    vec2 q = abs(vec2(dot(d, u), dot(d, v)) / t) - size;
    return smoothstep(soft, -soft, max(q.x, q.y));
}

// What the glass mirrors: a dark room with six lamps
vec3 room(vec3 d) {
    vec3 c = mix(vec3(.004, .006, .012), vec3(.02, .03, .06), d.y * .5 + .5);
    c += vec3(1., .98, .95) * 4.6 * lamp(d, normalize(vec3(-.45, .85, .55)), vec2(.55, .24), .10);
    c += vec3(.55, .75, 1.5) * 1.6 * lamp(d, normalize(vec3(.95, .12, .25)), vec2(.18, .8), .12);
    c += vec3(1.7, .62, .34) * 1.5 * lamp(d, normalize(vec3(-.9, -.45, .2)), vec2(.22, .7), .14);
    c += vec3(1.5, .45, .75) * 1.3 * lamp(d, normalize(vec3(.2, -.9, .35)), vec2(.6, .2), .16);
    c += vec3(.25, .55, 1.3) * lamp(d, normalize(vec3(.1, .35, -1.)), vec2(.7, .25), .3);
    c += vec3(1.7, .85, .35) * 1.2 * lamp(d, normalize(vec3(-.5, -.25, -1.)), vec2(.28, .4), .3);
    return c;
}

// How far it is to the surface, from outside (side 1) or from inside (-1). Negative: there is none
float march(vec3 from, vec3 way, float side) {
    float t = 0.;
    for (int i = 0; i < 150; i++) {
        float d = map(from + way * t) * side;
        if (d < .0004) return t;
        t += max(d, .0008);
        if (t > 6.) break;
    }
    return -1.;
}

// The color of a wavelength, 0 red to 1 violet; all of them together are white
vec3 spectrum(float l) {
    return max(vec3(0.), vec3(1.5) - abs(vec3(4. * l) - vec3(3.2, 2., .8))) * vec3(1.995, 1.778, 1.995);
}

void main() {
    vec2 px = gl_FragCoord.xy;
    state = uint(px.x) * 1973u + uint(px.y) * 9277u + uint(frame) * 26699u + 1u;
    rnd();
    rnd();
    vec2 uv = ((px + vec2(rnd(), rnd())) / res * 2. - 1.) * 1.5;
    float wave = rnd();
    float index = mix(1.47, 1.53, 1. - wave);
    vec3 from = vec3(uv * .93, 3.), way = normalize(vec3(uv * .022, -1.));
    vec3 left = vec3(1.), color = vec3(0.);
    bool inside = false, hit = false;
    for (int b = 0; b < 12; b++) {
        float t = march(from, way, inside ? -1. : 1.);
        if (t < 0.) {
            if (way.z < -.04) {
                vec2 h = (from + way * ((-1. - from.z) / way.z)).xy;
                color += left * (sky(h) + (hit ? room(way) : vec3(0.)));
            } else {
                color += left * room(way);
            }
            break;
        }
        vec3 p = from + way * t, n = normalAt(p);
        if (inside) {
            n = -n;
            // The glass glows along the way, and swallows most of what is not of its color
            vec3 e = glow(warmth(from + way * t * rnd()));
            color += left * e * (1. - exp(-t * 3.2)) * .62;
            left *= exp(-1.5 * (1.28 - e / 1.75) * t * 1.7);
        }
        hit = true;
        float e = inside ? index : 1. / index, c = clamp(-dot(way, n), 0., 1.);
        float r0 = pow((1. - index) / (1. + index), 2.), k = 1. - e * e * (1. - c * c);
        float mirrored = k < 0. ? 1. : r0 + (1. - r0) * pow(1. - (inside ? sqrt(k) : c), 5.);
        if (rnd() < mirrored) {
            way = reflect(way, n);
            from = p + n * .003;
        } else {
            way = normalize(e * way + (e * c - sqrt(k)) * n);
            from = p - n * .003;
            inside = !inside;
        }
    }
    if (hit) color *= spectrum(wave);
    o = vec4(min(color, vec3(14.)), 1.);
}
