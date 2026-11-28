package se.norrsken.tv.desktop.ui

// Skapad av windows/verktyg/scener/scener.py ur Polarnatts skuggare. Ändra inte här:
// ändra i scener.py (eller källorna bredvid den) och kör skriptet igen.

/**
 * Skuggarna till de levande bakgrunderna (LiveScenes.kt): SkSL för Skia på
 * Windows och GLSL ES 3.00 för OpenGL ES på Shield. Samma bild i båda.
 */
internal object SceneShaders {
    /** siden.agsl för Skia (Windows). */
    val SIDEN_SKSL: String = """
uniform float2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform float4 uView;
const float2 uTilt = float2(0.0, 0.0);
const float3 uTouch = float3(0.0, 0.0, 99.0);
const float3 uTouch2 = float3(0.0, 0.0, 99.0);
const float3 uTouch3 = float3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float touchWave(float x, vec2 tp, float age) {
    if (age >= 2.4) return 0.0;
    float d = abs(x - tp.x) - age * 0.45;
    return sin(d * 16.0) * exp(-d * d / 0.014) * exp(-age * 1.4) * 0.022;
}

float burst(vec2 p, vec2 tp, float age, float px) {
    if (age >= 2.4) return 0.0;
    float s = 0.0;
    float reach = (1.0 - exp(-age * 2.4)) * 0.14;
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        float a = fi * 1.0472 + hash12(vec2(fi, 3.0)) * 0.6;
        float r = reach * (0.6 + 0.4 * hash12(vec2(fi, 7.0)));
        vec2 q = tp + vec2(cos(a), sin(a)) * r + vec2(0.0, -age * 0.015);
        float d = length(p - q);
        float rad = 0.0016 + 0.0016 * hash12(vec2(fi, 11.0));
        s += smoothstep(rad + px, rad - px, d) + exp(-d / (rad * 2.2)) * 0.18;
    }
    return s * exp(-age * 1.5);
}

vec3 motes(vec2 p, float cell, float rmin, float rmax, float density, float speed, float t, float px, vec3 tint, float bokeh) {
    vec2 q = p + vec2(t * speed * 0.3, t * speed);
    vec2 g = floor(q / cell);
    vec3 col = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        vec2 o = vec2(float(j - (j / 2) * 2), float(j / 2));
        vec2 c = g + o - vec2(0.5);
        float h = hash12(c);
        if (h < density) {
            vec2 pos = (c + vec2(0.2) + vec2(hash12(c + 1.7), hash12(c + 4.1)) * 0.6) * cell;
            pos += vec2(sin(t * 0.21 + h * 40.0), cos(t * 0.17 + h * 30.0)) * cell * 0.08;
            float d = length(q - pos);
            float rad = mix(rmin, rmax, hash12(c + 9.3));
            float tw = 0.6 + 0.4 * sin(t * (0.45 + h * 1.1) + h * 60.0);
            float soft = mix(px, rad * 0.25, bokeh);
            float disc = smoothstep(rad + soft, rad - soft, d);
            float rim = (d - rad * 0.84) / (rad * 0.14 + px);
            float shape = disc * (1.0 - 0.5 * bokeh) + exp(-rim * rim) * 0.5 * bokeh * disc
                + exp(-d / (rad * 2.2)) * 0.14 * (1.0 - bokeh);
            col += tint * shape * tw * (0.45 + 0.55 * hash12(c + 2.2));
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;
    float hh = 0.5 * H / W * uView.x;

    vec2 focus = vec2(-0.5, hh * 0.8);
    float rr = length((p - focus) * vec2(1.0, 0.75));
    vec3 col = mix(c4 * 0.6, bg, smoothstep(0.0, 1.65, rr));

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;

    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float hw = 0.065 * sin(b1) + 0.016 * sin(b2);
    float dhw = 0.0975 * cos(b1) + 0.0592 * cos(b2);

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    vec2 tp2 = vec2((uTouch2.x - 0.5 * W) / W, (uTouch2.y - 0.5 * H) / W);
    vec2 tp3 = vec2((uTouch3.x - 0.5 * W) / W, (uTouch3.y - 0.5 * H) / W);
    cy += touchWave(p.x, tp1, uTouch.z) + touchWave(p.x, tp2, uTouch2.z) + touchWave(p.x, tp3, uTouch3.z);
    float dc = p.y - cy;
    float aw = abs(hw);

    col += c1 * exp(-dc * dc / (aw * aw + 0.004)) * 0.045;

    float inside = smoothstep(aw + 0.0025, aw - 0.0025, abs(dc));
    float dens = clamp(0.022 / (aw + 0.012), 0.0, 1.5);
    float rim = smoothstep(0.3, 1.0, abs(dc) / max(aw, 0.0005));
    float sheen = 0.5 + 0.5 * sin(sx * 2.4 - t * 0.33 + dc * 14.0);
    col += mix(c1, c2, 0.4) * inside * (0.016 + 0.035 * dens + 0.02 * rim) * (0.6 + 0.4 * sheen);

    float minTh = 0.75 * px;
    for (int i = 0; i < 5; i++) {
        float fi = float(i);
        float s = fi / 2.0 - 1.0;
        float edge = abs(s) > 0.99 ? 1.0 : 0.0;
        float wa = sx * (2.6 + fi * 0.31) + t * (0.3 + fi * 0.04) + fi * 1.7;
        float wk = 0.004 * (1.0 - s * s);
        float yk = cy + hw * s + wk * sin(wa);
        float slope = dcy + dhw * s + wk * (2.6 + fi * 0.31) * cos(wa);
        float d = abs(p.y - yk) * inversesqrt(1.0 + slope * slope);
        float run = 0.5 + 0.5 * sin(sx * 1.7 - t * 0.42 + fi * 0.9);
        float bright = mix(0.26 + 0.55 * run * run, 0.8 + 0.3 * run, edge);
        float th = max(mix(0.0009, 0.0014, edge), minTh);
        vec3 tint = mix(mix(c1, c2, 0.5 + 0.5 * s), lt, mix(0.3, 0.65, edge) * (0.5 + 0.5 * run));
        col += tint * (exp(-d * d / (th * th)) + exp(-d / 0.0045) * 0.085) * bright;
    }

    col += lt * exp(-aw / 0.006) * exp(-dc * dc / 0.0004) * 0.2;

    float near = exp(-dc * dc / (aw * aw + 0.02));
    vec2 pp = p - tilt * 0.02;
    col += motes(pp + vec2(uScroll * 0.04, 0.0), 0.19, 0.007, 0.013, 0.07, 0.005, t, px, mix(c1, c2, 0.5) * 0.3, 1.0) * (0.4 + 0.6 * near);
    col += motes(pp - tilt * 0.03 + vec2(uScroll * 0.12, 0.0), 0.06, 0.0009, 0.0017, 0.14, 0.012, t + 90.0, px, mix(c2, lt, 0.6), 0.0) * (0.1 + 0.9 * near);

    float b = burst(p, tp1, uTouch.z, px) + burst(p, tp2, uTouch2.z, px) + burst(p, tp3, uTouch3.z, px);
    col += mix(c2, lt, 0.7) * b;

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

half4 main(float2 fragCoord) {
    return half4(clamp(mainImage(fragCoord), 0.0, 1.0));
}
"""

    /** siden.agsl för OpenGL ES (Shield). */
    val SIDEN_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform vec4 uView;
const vec2 uTilt = vec2(0.0, 0.0);
const vec3 uTouch = vec3(0.0, 0.0, 99.0);
const vec3 uTouch2 = vec3(0.0, 0.0, 99.0);
const vec3 uTouch3 = vec3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float touchWave(float x, vec2 tp, float age) {
    if (age >= 2.4) return 0.0;
    float d = abs(x - tp.x) - age * 0.45;
    return sin(d * 16.0) * exp(-d * d / 0.014) * exp(-age * 1.4) * 0.022;
}

float burst(vec2 p, vec2 tp, float age, float px) {
    if (age >= 2.4) return 0.0;
    float s = 0.0;
    float reach = (1.0 - exp(-age * 2.4)) * 0.14;
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        float a = fi * 1.0472 + hash12(vec2(fi, 3.0)) * 0.6;
        float r = reach * (0.6 + 0.4 * hash12(vec2(fi, 7.0)));
        vec2 q = tp + vec2(cos(a), sin(a)) * r + vec2(0.0, -age * 0.015);
        float d = length(p - q);
        float rad = 0.0016 + 0.0016 * hash12(vec2(fi, 11.0));
        s += smoothstep(rad + px, rad - px, d) + exp(-d / (rad * 2.2)) * 0.18;
    }
    return s * exp(-age * 1.5);
}

vec3 motes(vec2 p, float cell, float rmin, float rmax, float density, float speed, float t, float px, vec3 tint, float bokeh) {
    vec2 q = p + vec2(t * speed * 0.3, t * speed);
    vec2 g = floor(q / cell);
    vec3 col = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        vec2 o = vec2(float(j - (j / 2) * 2), float(j / 2));
        vec2 c = g + o - vec2(0.5);
        float h = hash12(c);
        if (h < density) {
            vec2 pos = (c + vec2(0.2) + vec2(hash12(c + 1.7), hash12(c + 4.1)) * 0.6) * cell;
            pos += vec2(sin(t * 0.21 + h * 40.0), cos(t * 0.17 + h * 30.0)) * cell * 0.08;
            float d = length(q - pos);
            float rad = mix(rmin, rmax, hash12(c + 9.3));
            float tw = 0.6 + 0.4 * sin(t * (0.45 + h * 1.1) + h * 60.0);
            float soft = mix(px, rad * 0.25, bokeh);
            float disc = smoothstep(rad + soft, rad - soft, d);
            float rim = (d - rad * 0.84) / (rad * 0.14 + px);
            float shape = disc * (1.0 - 0.5 * bokeh) + exp(-rim * rim) * 0.5 * bokeh * disc
                + exp(-d / (rad * 2.2)) * 0.14 * (1.0 - bokeh);
            col += tint * shape * tw * (0.45 + 0.55 * hash12(c + 2.2));
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;
    float hh = 0.5 * H / W * uView.x;

    vec2 focus = vec2(-0.5, hh * 0.8);
    float rr = length((p - focus) * vec2(1.0, 0.75));
    vec3 col = mix(c4 * 0.6, bg, smoothstep(0.0, 1.65, rr));

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;

    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float hw = 0.065 * sin(b1) + 0.016 * sin(b2);
    float dhw = 0.0975 * cos(b1) + 0.0592 * cos(b2);

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    vec2 tp2 = vec2((uTouch2.x - 0.5 * W) / W, (uTouch2.y - 0.5 * H) / W);
    vec2 tp3 = vec2((uTouch3.x - 0.5 * W) / W, (uTouch3.y - 0.5 * H) / W);
    cy += touchWave(p.x, tp1, uTouch.z) + touchWave(p.x, tp2, uTouch2.z) + touchWave(p.x, tp3, uTouch3.z);
    float dc = p.y - cy;
    float aw = abs(hw);

    col += c1 * exp(-dc * dc / (aw * aw + 0.004)) * 0.045;

    float inside = smoothstep(aw + 0.0025, aw - 0.0025, abs(dc));
    float dens = clamp(0.022 / (aw + 0.012), 0.0, 1.5);
    float rim = smoothstep(0.3, 1.0, abs(dc) / max(aw, 0.0005));
    float sheen = 0.5 + 0.5 * sin(sx * 2.4 - t * 0.33 + dc * 14.0);
    col += mix(c1, c2, 0.4) * inside * (0.016 + 0.035 * dens + 0.02 * rim) * (0.6 + 0.4 * sheen);

    float minTh = 0.75 * px;
    for (int i = 0; i < 5; i++) {
        float fi = float(i);
        float s = fi / 2.0 - 1.0;
        float edge = abs(s) > 0.99 ? 1.0 : 0.0;
        float wa = sx * (2.6 + fi * 0.31) + t * (0.3 + fi * 0.04) + fi * 1.7;
        float wk = 0.004 * (1.0 - s * s);
        float yk = cy + hw * s + wk * sin(wa);
        float slope = dcy + dhw * s + wk * (2.6 + fi * 0.31) * cos(wa);
        float d = abs(p.y - yk) * inversesqrt(1.0 + slope * slope);
        float run = 0.5 + 0.5 * sin(sx * 1.7 - t * 0.42 + fi * 0.9);
        float bright = mix(0.26 + 0.55 * run * run, 0.8 + 0.3 * run, edge);
        float th = max(mix(0.0009, 0.0014, edge), minTh);
        vec3 tint = mix(mix(c1, c2, 0.5 + 0.5 * s), lt, mix(0.3, 0.65, edge) * (0.5 + 0.5 * run));
        col += tint * (exp(-d * d / (th * th)) + exp(-d / 0.0045) * 0.085) * bright;
    }

    col += lt * exp(-aw / 0.006) * exp(-dc * dc / 0.0004) * 0.2;

    float near = exp(-dc * dc / (aw * aw + 0.02));
    vec2 pp = p - tilt * 0.02;
    col += motes(pp + vec2(uScroll * 0.04, 0.0), 0.19, 0.007, 0.013, 0.07, 0.005, t, px, mix(c1, c2, 0.5) * 0.3, 1.0) * (0.4 + 0.6 * near);
    col += motes(pp - tilt * 0.03 + vec2(uScroll * 0.12, 0.0), 0.06, 0.0009, 0.0017, 0.14, 0.012, t + 90.0, px, mix(c2, lt, 0.6), 0.0) * (0.1 + 0.9 * near);

    float b = burst(p, tp1, uTouch.z, px) + burst(p, tp2, uTouch2.z, px) + burst(p, tp3, uTouch3.z, px);
    col += mix(c2, lt, 0.7) * b;

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** vatten.agsl för Skia (Windows). */
    val VATTEN_SKSL: String = """
uniform float2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform float4 uView;
const float2 uTilt = float2(0.0, 0.0);
const float3 uTouch = float3(0.0, 0.0, 99.0);
const float3 uPing = float3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

const float4 uCharge = float4(1.0, 0.0, 99.0, 1.0);

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float caustic(vec2 uv, float time) {
    vec2 p = mod(uv * 6.2832, 6.2832) - 250.0;
    vec2 i = p;
    float c = 1.0;
    for (int n = 0; n < 4; n++) {
        float tn = time * (1.0 - 3.5 / float(n + 1));
        i = p + vec2(cos(tn - i.x) + sin(tn + i.y), sin(tn - i.y) + cos(tn + i.x));
        c += 1.0 / length(vec2(p.x / (sin(i.x + tn) / 0.005), p.y / (cos(i.y + tn) / 0.005)));
    }
    c /= 4.0;
    c = 1.17 - pow(c, 1.4);
    return pow(abs(c), 7.0);
}

vec3 motes(vec2 p, float cell, float rmin, float rmax, float density, float speed, float t, float px, vec3 tint) {
    vec2 q = p + vec2(t * speed * 0.3, t * speed);
    vec2 g = floor(q / cell);
    vec3 col = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        vec2 o = vec2(float(j - (j / 2) * 2), float(j / 2));
        vec2 c = g + o - vec2(0.5);
        float h = hash12(c);
        if (h < density) {
            vec2 pos = (c + vec2(0.2) + vec2(hash12(c + 1.7), hash12(c + 4.1)) * 0.6) * cell;
            float d = length(q - pos);
            float rad = mix(rmin, rmax, hash12(c + 9.3));
            float tw = 0.6 + 0.4 * sin(t * (0.45 + h * 1.1) + h * 60.0);
            float soft = rad * 0.25;
            float disc = smoothstep(rad + soft, rad - soft, d);
            float rim = (d - rad * 0.84) / (rad * 0.14 + px);
            col += tint * (disc * 0.5 + exp(-rim * rim) * 0.5 * disc) * tw * (0.45 + 0.55 * hash12(c + 2.2));
        }
    }
    return col;
}

vec3 room(vec2 p, float t, float px, vec3 bg, vec3 c1, vec3 c2, vec3 c4) {
    float hh = 0.5 * uRes.y / uRes.x * uView.x;
    vec2 focus = vec2(-0.45, hh * 0.75);
    float rr = length((p - focus) * vec2(1.0, 0.75));
    vec3 col = mix(c4 * 0.75, bg, smoothstep(0.0, 1.7, rr));
    vec2 f2 = vec2(0.55, -hh * 0.6);
    col += c1 * 0.035 * exp(-dot(p - f2, p - f2) / 0.25);

    vec2 l1 = p - vec2(0.24 + 0.03 * sin(t * 0.07), -0.2);
    col += mix(c2, c1, 0.35) * 0.11 * exp(-dot(l1, l1) / 0.018);
    vec2 l2 = p - vec2(-0.3, 0.02 + 0.02 * sin(t * 0.05 + 1.0));
    col += c1 * 0.07 * exp(-dot(l2, l2) / 0.03);
    vec2 l3 = p - vec2(0.05, -0.02);
    col += mix(c2, vec3(1.0), 0.3) * 0.05 * exp(-dot(l3, l3) / 0.004);
    col += motes(p, 0.15, 0.006, 0.016, 0.12, 0.004, t, px, mix(c1, c2, 0.5) * 0.4);
    return col;
}

vec3 studio(vec3 R, vec3 c1, vec3 c2, vec3 lt, vec3 c4) {
    float up = -R.y;
    vec3 col = c4 * 0.1 + c1 * 0.02;

    float bx = abs(R.x + 0.16);
    float box = smoothstep(0.35, 0.375, up) * smoothstep(0.5, 0.475, up) * smoothstep(0.5, 0.44, bx) * step(0.0, R.z);
    col += lt * box * (6.0 + 12.0 * exp(-bx * bx / 0.03)) * (0.8 + 0.2 * smoothstep(0.35, 0.43, up));
    float strip = smoothstep(0.66, 0.74, R.x) * smoothstep(0.34, 0.26, abs(R.y + 0.05)) * step(0.0, R.z);
    col += mix(lt, c2, 0.35) * strip * 1.4;
    col += c1 * smoothstep(0.2, 0.9, R.y) * 0.14;

    col += mix(c1, c2, 0.5) * smoothstep(-0.2, -0.85, R.z) * 0.55 + lt * smoothstep(-0.75, -0.97, R.z) * 0.35;
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;

    float on = clamp(uCharge.y, 0.0, 1.0);
    float xf = mix(9.0, -0.5 + clamp(uCharge.x, 0.0, 1.0), on);
    float full = clamp(uCharge.w, 0.0, 1.0);
    float rush = on * (1.0 - full);
    float flow = t * (0.045 + 0.09 * rush);

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;
    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float yv = 0.0;
    float yd = 0.0;
    float tv = 0.0;
    cy += yv;
    dcy += yd / 0.052;
    float psi = b1 + tv;

    float Wd = 0.128 * (1.0 + 0.14 * sin(b2));
    float Td = 0.058;
    float cphi = sin(psi);
    float sphi = -cos(psi);
    float cosS = inversesqrt(1.0 + dcy * dcy);
    float dcp = (p.y - cy) * cosS;
    float halfApp = sqrt(Wd * Wd * cphi * cphi + Td * Td * sphi * sphi);
    float edge = abs(dcp) - halfApp;

    vec3 col = room(p, t, px, bg, c1, c2, c4);

    col += c1 * exp(-max(edge, 0.0) / 0.035) * 0.05 * smoothstep(0.03, -0.03, p.x - xf);

    float cover = smoothstep(1.3 * px, -1.3 * px, edge);
    if (cover > 0.0) {

        float iw = 1.0 / (Wd * Wd);
        float it = 1.0 / (Td * Td);
        float A = sphi * sphi * iw + cphi * cphi * it;
        float B = 2.0 * dcp * cphi * sphi * (iw - it);
        float C = dcp * dcp * (cphi * cphi * iw + sphi * sphi * it) - 1.0;
        float sq = sqrt(max(B * B - 4.0 * A * C, 0.0));
        float zf = (-B + sq) / (2.0 * A);
        float L = sq / A;
        float la = dcp * cphi + zf * sphi;
        float lb = -dcp * sphi + zf * cphi;
        float gy = la * iw * cphi - lb * it * sphi;
        float gz = la * iw * sphi + lb * it * cphi;
        vec3 N = normalize(vec3(-dcy * gy * cosS, gy * cosS, gz));
        float across = la / Wd;

        float r1 = p.x * 62.0 - flow * 30.0 + across * 5.0;
        float r2 = p.x * 37.0 + across * 13.0 - t * 1.7;
        float r3 = p.x * 113.0 - flow * 55.0 - across * 9.0 + t * 0.8;
        N.x += 0.016 * cos(r1) + 0.012 * cos(r2) + 0.006 * cos(r3);
        N.y += 0.014 * sin(r2 * 0.9 + 1.0) + 0.008 * sin(r1 * 1.3) + 0.006 * sin(r3 + 2.0);
        N = normalize(N);
        float ndv = clamp(N.z, 0.0, 1.0);

        float front = xf + 0.006 * (1.0 - across * across);
        float wet = smoothstep(front + 0.0025, front - 0.0025, p.x);

        vec2 off = -N.xy * (0.085 + 0.7 * L);
        vec3 behind;
        behind.r = room(p + off * 0.97, t, px, bg, c1, c2, c4).r;
        behind.g = room(p + off, t, px, bg, c1, c2, c4).g;
        behind.b = room(p + off * 1.04, t, px, bg, c1, c2, c4).b;
        vec3 tint = normalize(c2 + c1 * 0.6 + 0.0001);
        vec3 sigma = (1.0 - tint) * 34.0 + 2.5;
        vec3 trans = exp(-sigma * L);

        float ca = caustic(vec2((p.x - flow) * 2.3, across * 0.55 + zf * 4.0), t * 0.55);
        float ca2 = caustic(vec2((p.x - flow * 1.3) * 4.1 + 0.37, across * 0.9 - zf * 3.0), t * 0.7 + 3.0);
        float cl = pow(ca, 2.0) * 0.75 + pow(ca2, 2.0) * 0.4;
        vec3 inner = mix(c1, c2, 0.5) * (1.0 - trans.g) * 0.03 + mix(c2, lt, 0.5) * cl * (0.08 + 2.8 * L);
        vec3 water = behind * trans + inner;

        float F = 0.02 + 0.98 * pow(1.0 - ndv, 5.0);
        vec3 R = vec3(2.0 * N.z * N.x, 2.0 * N.z * N.y, 2.0 * N.z * N.z - 1.0);
        vec3 refl = studio(R, c1, c2, lt, c4);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(N, Hk), 0.0);

        float spec = pow(nh, 1400.0) * 3.2 + pow(nh, 120.0) * 0.05 + pow(nh, 6000.0) * 9.0;
        water = mix(water, refl, F) + lt * spec;

        float cellW = 0.052;
        float bx = p.x - flow * 1.6;
        float gc = floor(bx / cellW);
        float bub = 0.0;
        float bubRim = 0.0;
        float bubDark = 0.0;
        for (int k = 0; k < 3; k++) {
            float ci = gc + float(k) - 1.0;
            for (int m = 0; m < 1; m++) {
                vec2 seed = vec2(ci, float(m) * 7.1);
                float hb = hash12(seed);
                if (hb < 0.42) {
                    float rb = mix(0.0028, 0.013, pow(hash12(seed + 3.3), 2.5));
                    float s = (hash12(seed + 1.9) * 2.0 - 1.0) * 0.78;
                    float wob = sin(t * (1.5 + hb * 2.0) + hb * 30.0) * 0.004;
                    float bcx = (ci + 0.15 + 0.7 * hash12(seed + 5.7)) * cellW + flow * 1.6 + wob;
                    vec2 bc = vec2(bcx, cy + s * halfApp / cosS);
                    vec2 dv = p - bc;
                    float db = length(dv);
                    float inside = smoothstep(rb + px, rb - px, db);
                    float rimb = exp(-pow((db - rb * 0.9) / (rb * 0.07 + px * 0.7), 2.0));
                    vec2 hv = dv + vec2(0.32, 0.42) * rb;
                    float hl = exp(-dot(hv, hv) / (rb * rb * 0.03));
                    vec2 hv2 = dv - vec2(0.3, 0.35) * rb;
                    float hl2 = exp(-dot(hv2, hv2) / (rb * rb * 0.06)) * 0.25;
                    bub += (hl + hl2) * inside;
                    bubRim += rimb * inside * (0.5 + 0.5 * smoothstep(rb * 0.3, -rb * 0.6, dv.x + dv.y));
                    bubDark += inside * smoothstep(rb * 0.45, rb * 0.95, db);
                }
            }
        }
        float inWater = wet * smoothstep(0.95, 0.75, abs(across));
        water = water * (1.0 - 0.55 * bubDark * inWater) + lt * (bubRim * 0.7 + bub * 1.6) * inWater;

        float Fg = 0.04 + 0.96 * pow(1.0 - ndv, 5.0);
        vec3 glass = room(p + off * 0.15, t, px, bg, c1, c2, c4) * 0.9 + refl * Fg + lt * pow(nh, 300.0) * 3.0;

        float fz = (p.x - front) / 0.004;
        vec3 meniscus = mix(c2, lt, 0.7) * exp(-fz * fz) * 0.9 * on;
        float foamZone = smoothstep(front - 0.045, front - 0.004, p.x) * wet * rush;
        float foam = 0.0;
        if (foamZone > 0.0) {
            vec2 fq = vec2((p.x - front) * 260.0 + t * 7.0, dcp * 300.0);
            float f1 = hash12(floor(fq)) * hash12(floor(fq * 0.5) + 3.0);
            vec2 fr2 = fract(fq) - 0.5;
            foam = smoothstep(0.32, 0.0, length(fr2)) * step(0.55, f1) * foamZone;
        }
        vec3 liquid = water + meniscus + lt * foam * 0.9;
        vec3 tube = mix(glass, liquid, wet) + meniscus * (1.0 - wet);
        col = mix(col, tube, cover);
    }

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    if (uTouch.z < 2.4) {
        float dt1 = length(p - tp1);
        col += mix(c1, lt, 0.5) * exp(-dt1 * dt1 / 0.004) * 0.1 * exp(-uTouch.z * 1.5);
    }
    if (uPing.z < 2.4) {
        vec2 tpp = vec2((uPing.x - 0.5 * W) / W, (uPing.y - 0.5 * H) / W);
        float dp = length(p - tpp);
        float wp = (dp - uPing.z * 0.25) / 0.006;
        col += mix(c2, lt, 0.6) * (exp(-wp * wp) * 0.3 + exp(-dp * dp / 0.0012) * 0.5) * exp(-uPing.z * 2.2);
    }

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

half4 main(float2 fragCoord) {
    return half4(clamp(mainImage(fragCoord), 0.0, 1.0));
}
"""

    /** vatten.agsl för OpenGL ES (Shield). */
    val VATTEN_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform vec4 uView;
const vec2 uTilt = vec2(0.0, 0.0);
const vec3 uTouch = vec3(0.0, 0.0, 99.0);
const vec3 uPing = vec3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

const vec4 uCharge = vec4(1.0, 0.0, 99.0, 1.0);

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float caustic(vec2 uv, float time) {
    vec2 p = mod(uv * 6.2832, 6.2832) - 250.0;
    vec2 i = p;
    float c = 1.0;
    for (int n = 0; n < 4; n++) {
        float tn = time * (1.0 - 3.5 / float(n + 1));
        i = p + vec2(cos(tn - i.x) + sin(tn + i.y), sin(tn - i.y) + cos(tn + i.x));
        c += 1.0 / length(vec2(p.x / (sin(i.x + tn) / 0.005), p.y / (cos(i.y + tn) / 0.005)));
    }
    c /= 4.0;
    c = 1.17 - pow(c, 1.4);
    return pow(abs(c), 7.0);
}

vec3 motes(vec2 p, float cell, float rmin, float rmax, float density, float speed, float t, float px, vec3 tint) {
    vec2 q = p + vec2(t * speed * 0.3, t * speed);
    vec2 g = floor(q / cell);
    vec3 col = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        vec2 o = vec2(float(j - (j / 2) * 2), float(j / 2));
        vec2 c = g + o - vec2(0.5);
        float h = hash12(c);
        if (h < density) {
            vec2 pos = (c + vec2(0.2) + vec2(hash12(c + 1.7), hash12(c + 4.1)) * 0.6) * cell;
            float d = length(q - pos);
            float rad = mix(rmin, rmax, hash12(c + 9.3));
            float tw = 0.6 + 0.4 * sin(t * (0.45 + h * 1.1) + h * 60.0);
            float soft = rad * 0.25;
            float disc = smoothstep(rad + soft, rad - soft, d);
            float rim = (d - rad * 0.84) / (rad * 0.14 + px);
            col += tint * (disc * 0.5 + exp(-rim * rim) * 0.5 * disc) * tw * (0.45 + 0.55 * hash12(c + 2.2));
        }
    }
    return col;
}

vec3 room(vec2 p, float t, float px, vec3 bg, vec3 c1, vec3 c2, vec3 c4) {
    float hh = 0.5 * uRes.y / uRes.x * uView.x;
    vec2 focus = vec2(-0.45, hh * 0.75);
    float rr = length((p - focus) * vec2(1.0, 0.75));
    vec3 col = mix(c4 * 0.75, bg, smoothstep(0.0, 1.7, rr));
    vec2 f2 = vec2(0.55, -hh * 0.6);
    col += c1 * 0.035 * exp(-dot(p - f2, p - f2) / 0.25);

    vec2 l1 = p - vec2(0.24 + 0.03 * sin(t * 0.07), -0.2);
    col += mix(c2, c1, 0.35) * 0.11 * exp(-dot(l1, l1) / 0.018);
    vec2 l2 = p - vec2(-0.3, 0.02 + 0.02 * sin(t * 0.05 + 1.0));
    col += c1 * 0.07 * exp(-dot(l2, l2) / 0.03);
    vec2 l3 = p - vec2(0.05, -0.02);
    col += mix(c2, vec3(1.0), 0.3) * 0.05 * exp(-dot(l3, l3) / 0.004);
    col += motes(p, 0.15, 0.006, 0.016, 0.12, 0.004, t, px, mix(c1, c2, 0.5) * 0.4);
    return col;
}

vec3 studio(vec3 R, vec3 c1, vec3 c2, vec3 lt, vec3 c4) {
    float up = -R.y;
    vec3 col = c4 * 0.1 + c1 * 0.02;

    float bx = abs(R.x + 0.16);
    float box = smoothstep(0.35, 0.375, up) * smoothstep(0.5, 0.475, up) * smoothstep(0.5, 0.44, bx) * step(0.0, R.z);
    col += lt * box * (6.0 + 12.0 * exp(-bx * bx / 0.03)) * (0.8 + 0.2 * smoothstep(0.35, 0.43, up));
    float strip = smoothstep(0.66, 0.74, R.x) * smoothstep(0.34, 0.26, abs(R.y + 0.05)) * step(0.0, R.z);
    col += mix(lt, c2, 0.35) * strip * 1.4;
    col += c1 * smoothstep(0.2, 0.9, R.y) * 0.14;

    col += mix(c1, c2, 0.5) * smoothstep(-0.2, -0.85, R.z) * 0.55 + lt * smoothstep(-0.75, -0.97, R.z) * 0.35;
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;

    float on = clamp(uCharge.y, 0.0, 1.0);
    float xf = mix(9.0, -0.5 + clamp(uCharge.x, 0.0, 1.0), on);
    float full = clamp(uCharge.w, 0.0, 1.0);
    float rush = on * (1.0 - full);
    float flow = t * (0.045 + 0.09 * rush);

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;
    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float yv = 0.0;
    float yd = 0.0;
    float tv = 0.0;
    cy += yv;
    dcy += yd / 0.052;
    float psi = b1 + tv;

    float Wd = 0.128 * (1.0 + 0.14 * sin(b2));
    float Td = 0.058;
    float cphi = sin(psi);
    float sphi = -cos(psi);
    float cosS = inversesqrt(1.0 + dcy * dcy);
    float dcp = (p.y - cy) * cosS;
    float halfApp = sqrt(Wd * Wd * cphi * cphi + Td * Td * sphi * sphi);
    float edge = abs(dcp) - halfApp;

    vec3 col = room(p, t, px, bg, c1, c2, c4);

    col += c1 * exp(-max(edge, 0.0) / 0.035) * 0.05 * smoothstep(0.03, -0.03, p.x - xf);

    float cover = smoothstep(1.3 * px, -1.3 * px, edge);
    if (cover > 0.0) {

        float iw = 1.0 / (Wd * Wd);
        float it = 1.0 / (Td * Td);
        float A = sphi * sphi * iw + cphi * cphi * it;
        float B = 2.0 * dcp * cphi * sphi * (iw - it);
        float C = dcp * dcp * (cphi * cphi * iw + sphi * sphi * it) - 1.0;
        float sq = sqrt(max(B * B - 4.0 * A * C, 0.0));
        float zf = (-B + sq) / (2.0 * A);
        float L = sq / A;
        float la = dcp * cphi + zf * sphi;
        float lb = -dcp * sphi + zf * cphi;
        float gy = la * iw * cphi - lb * it * sphi;
        float gz = la * iw * sphi + lb * it * cphi;
        vec3 N = normalize(vec3(-dcy * gy * cosS, gy * cosS, gz));
        float across = la / Wd;

        float r1 = p.x * 62.0 - flow * 30.0 + across * 5.0;
        float r2 = p.x * 37.0 + across * 13.0 - t * 1.7;
        float r3 = p.x * 113.0 - flow * 55.0 - across * 9.0 + t * 0.8;
        N.x += 0.016 * cos(r1) + 0.012 * cos(r2) + 0.006 * cos(r3);
        N.y += 0.014 * sin(r2 * 0.9 + 1.0) + 0.008 * sin(r1 * 1.3) + 0.006 * sin(r3 + 2.0);
        N = normalize(N);
        float ndv = clamp(N.z, 0.0, 1.0);

        float front = xf + 0.006 * (1.0 - across * across);
        float wet = smoothstep(front + 0.0025, front - 0.0025, p.x);

        vec2 off = -N.xy * (0.085 + 0.7 * L);
        vec3 behind;
        behind.r = room(p + off * 0.97, t, px, bg, c1, c2, c4).r;
        behind.g = room(p + off, t, px, bg, c1, c2, c4).g;
        behind.b = room(p + off * 1.04, t, px, bg, c1, c2, c4).b;
        vec3 tint = normalize(c2 + c1 * 0.6 + 0.0001);
        vec3 sigma = (1.0 - tint) * 34.0 + 2.5;
        vec3 trans = exp(-sigma * L);

        float ca = caustic(vec2((p.x - flow) * 2.3, across * 0.55 + zf * 4.0), t * 0.55);
        float ca2 = caustic(vec2((p.x - flow * 1.3) * 4.1 + 0.37, across * 0.9 - zf * 3.0), t * 0.7 + 3.0);
        float cl = pow(ca, 2.0) * 0.75 + pow(ca2, 2.0) * 0.4;
        vec3 inner = mix(c1, c2, 0.5) * (1.0 - trans.g) * 0.03 + mix(c2, lt, 0.5) * cl * (0.08 + 2.8 * L);
        vec3 water = behind * trans + inner;

        float F = 0.02 + 0.98 * pow(1.0 - ndv, 5.0);
        vec3 R = vec3(2.0 * N.z * N.x, 2.0 * N.z * N.y, 2.0 * N.z * N.z - 1.0);
        vec3 refl = studio(R, c1, c2, lt, c4);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(N, Hk), 0.0);

        float spec = pow(nh, 1400.0) * 3.2 + pow(nh, 120.0) * 0.05 + pow(nh, 6000.0) * 9.0;
        water = mix(water, refl, F) + lt * spec;

        float cellW = 0.052;
        float bx = p.x - flow * 1.6;
        float gc = floor(bx / cellW);
        float bub = 0.0;
        float bubRim = 0.0;
        float bubDark = 0.0;
        for (int k = 0; k < 3; k++) {
            float ci = gc + float(k) - 1.0;
            for (int m = 0; m < 1; m++) {
                vec2 seed = vec2(ci, float(m) * 7.1);
                float hb = hash12(seed);
                if (hb < 0.42) {
                    float rb = mix(0.0028, 0.013, pow(hash12(seed + 3.3), 2.5));
                    float s = (hash12(seed + 1.9) * 2.0 - 1.0) * 0.78;
                    float wob = sin(t * (1.5 + hb * 2.0) + hb * 30.0) * 0.004;
                    float bcx = (ci + 0.15 + 0.7 * hash12(seed + 5.7)) * cellW + flow * 1.6 + wob;
                    vec2 bc = vec2(bcx, cy + s * halfApp / cosS);
                    vec2 dv = p - bc;
                    float db = length(dv);
                    float inside = smoothstep(rb + px, rb - px, db);
                    float rimb = exp(-pow((db - rb * 0.9) / (rb * 0.07 + px * 0.7), 2.0));
                    vec2 hv = dv + vec2(0.32, 0.42) * rb;
                    float hl = exp(-dot(hv, hv) / (rb * rb * 0.03));
                    vec2 hv2 = dv - vec2(0.3, 0.35) * rb;
                    float hl2 = exp(-dot(hv2, hv2) / (rb * rb * 0.06)) * 0.25;
                    bub += (hl + hl2) * inside;
                    bubRim += rimb * inside * (0.5 + 0.5 * smoothstep(rb * 0.3, -rb * 0.6, dv.x + dv.y));
                    bubDark += inside * smoothstep(rb * 0.45, rb * 0.95, db);
                }
            }
        }
        float inWater = wet * smoothstep(0.95, 0.75, abs(across));
        water = water * (1.0 - 0.55 * bubDark * inWater) + lt * (bubRim * 0.7 + bub * 1.6) * inWater;

        float Fg = 0.04 + 0.96 * pow(1.0 - ndv, 5.0);
        vec3 glass = room(p + off * 0.15, t, px, bg, c1, c2, c4) * 0.9 + refl * Fg + lt * pow(nh, 300.0) * 3.0;

        float fz = (p.x - front) / 0.004;
        vec3 meniscus = mix(c2, lt, 0.7) * exp(-fz * fz) * 0.9 * on;
        float foamZone = smoothstep(front - 0.045, front - 0.004, p.x) * wet * rush;
        float foam = 0.0;
        if (foamZone > 0.0) {
            vec2 fq = vec2((p.x - front) * 260.0 + t * 7.0, dcp * 300.0);
            float f1 = hash12(floor(fq)) * hash12(floor(fq * 0.5) + 3.0);
            vec2 fr2 = fract(fq) - 0.5;
            foam = smoothstep(0.32, 0.0, length(fr2)) * step(0.55, f1) * foamZone;
        }
        vec3 liquid = water + meniscus + lt * foam * 0.9;
        vec3 tube = mix(glass, liquid, wet) + meniscus * (1.0 - wet);
        col = mix(col, tube, cover);
    }

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    if (uTouch.z < 2.4) {
        float dt1 = length(p - tp1);
        col += mix(c1, lt, 0.5) * exp(-dt1 * dt1 / 0.004) * 0.1 * exp(-uTouch.z * 1.5);
    }
    if (uPing.z < 2.4) {
        vec2 tpp = vec2((uPing.x - 0.5 * W) / W, (uPing.y - 0.5 * H) / W);
        float dp = length(p - tpp);
        float wp = (dp - uPing.z * 0.25) / 0.006;
        col += mix(c2, lt, 0.6) * (exp(-wp * wp) * 0.3 + exp(-dp * dp / 0.0012) * 0.5) * exp(-uPing.z * 2.2);
    }

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** lava.agsl för Skia (Windows). */
    val LAVA_SKSL: String = """
uniform float2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform float4 uView;
const float2 uTilt = float2(0.0, 0.0);
const float3 uTouch = float3(0.0, 0.0, 99.0);
const float3 uPing = float3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

const float4 uCharge = float4(1.0, 0.0, 99.0, 1.0);

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm3(vec2 p) {
    float v = vnoise(p) * 0.55;
    v += vnoise(p * 2.03 + 7.1) * 0.28;
    v += vnoise(p * 4.11 + 3.7) * 0.17;
    return v;
}

vec3 glow(float T, vec3 c1, vec3 c2, vec3 lt) {
    float t2 = T * T;
    float t4 = t2 * t2;
    return c1 * t2 * 2.2 + c2 * t4 * 3.0 + lt * t4 * t4 * 5.5;
}

vec4 plates(vec2 q, float t) {
    vec2 g = floor(q);
    vec2 f = fract(q);
    float d1 = 9.0;
    float d2 = 9.0;
    vec2 r1 = vec2(0.0);
    vec2 r2 = vec2(0.0);
    float id = 0.0;
    for (int j = 0; j < 9; j++) {
        vec2 o = vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        vec2 h = hash22(g + o);
        vec2 pt = o + 0.5 + 0.38 * sin(t * (0.25 + 0.2 * h) + h * 6.2832);
        vec2 r = pt - f;
        float d = dot(r, r);
        if (d < d1) {
            d2 = d1;
            r2 = r1;
            d1 = d;
            r1 = r;
            id = h.x;
        } else if (d < d2) {
            d2 = d;
            r2 = r;
        }
    }
    float e1 = sqrt(d1);
    float e2 = sqrt(d2);

    vec2 grad = normalize(r1 / max(e1, 0.0001) - r2 / max(e2, 0.0001) + 0.0001);
    return vec4(e2 - e1, id, grad);
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;
    float hh = 0.5 * H / W * uView.x;

    float on = clamp(uCharge.y, 0.0, 1.0);
    float xf = mix(9.0, -0.5 + clamp(uCharge.x, 0.0, 1.0), on);
    float full = clamp(uCharge.w, 0.0, 1.0);
    float rush = on * (1.0 - full);
    float flow = t * (0.022 + 0.05 * rush);

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;
    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float yv = 0.0;
    float yd = 0.0;
    float tv = 0.0;
    cy += yv;
    dcy += yd / 0.052;
    float psi = b1 + tv;
    float Wd = 0.124 * (1.0 + 0.14 * sin(b2));
    float Td = 0.062;
    float cphi = sin(psi);
    float sphi = -cos(psi);
    float cosS = inversesqrt(1.0 + dcy * dcy);
    float dc = p.y - cy;
    float dcp = dc * cosS;
    float halfApp = sqrt(Wd * Wd * cphi * cphi + Td * Td * sphi * sphi);
    float edge = abs(dcp) - halfApp;

    float heatHere = mix(0.32, 1.0, smoothstep(xf + 0.16, xf - 0.1, p.x));

    vec3 col = bg + c4 * 0.25 * exp(-length(p - vec2(-0.3, hh * 0.9)) / 0.8);
    float near = exp(-max(edge, 0.0) / 0.09);
    col += c1 * 0.12 * near * heatHere + c4 * 0.35 * exp(-max(edge, 0.0) / 0.25) * heatHere;

    float above = -dc;
    if (above > -0.05 && above < 0.75) {
        vec2 sp = vec2(p.x * 2.2 + sin(p.y * 3.0 + t * 0.1) * 0.25, p.y * 2.2 + t * 0.07);
        float sm = fbm3(sp + vec2(fbm3(sp * 1.7 + t * 0.03) * 0.8, 0.0));
        float rise = smoothstep(-0.05, 0.08, above) * exp(-above / 0.32);
        float lit = exp(-max(above, 0.0) / 0.18);
        col += mix(c4, c1, lit * 0.6) * pow(sm, 2.4) * rise * (0.5 + 0.9 * lit) * heatHere;
    }

    float cover = smoothstep(1.3 * px, -1.3 * px, edge);
    if (cover > 0.0) {

        float iw = 1.0 / (Wd * Wd);
        float it = 1.0 / (Td * Td);
        float A = sphi * sphi * iw + cphi * cphi * it;
        float B = 2.0 * dcp * cphi * sphi * (iw - it);
        float C = dcp * dcp * (cphi * cphi * iw + sphi * sphi * it) - 1.0;
        float sq = sqrt(max(B * B - 4.0 * A * C, 0.0));
        float zf = (-B + sq) / (2.0 * A);
        float la = dcp * cphi + zf * sphi;
        float lb = -dcp * sphi + zf * cphi;
        float gy = la * iw * cphi - lb * it * sphi;
        float gz = la * iw * sphi + lb * it * cphi;
        vec3 N = normalize(vec3(-dcy * gy * cosS, gy * cosS, gz));

        float around = atan(lb / Td, la / Wd);
        float across = la / Wd;

        vec2 uvl = vec2((p.x - flow) * 11.0, around * 1.25);
        vec2 warp = vec2(fbm3(uvl * 0.55 + vec2(0.0, t * 0.05)), fbm3(uvl * 0.55 + vec2(5.2, -t * 0.04))) - 0.5;
        vec2 q = uvl + warp * 1.6;
        vec4 pl = plates(q, t);
        float crack = pl.x;

        float melt = smoothstep(0.52, 0.78, fbm3(vec2((p.x - flow * 1.2) * 3.2, around * 0.6) + vec2(t * 0.03, 1.3)));

        float core = 1.0 - 0.45 * across * across;
        float flick = 0.88 + 0.12 * vnoise(q * 1.7 + t * 1.3);
        float hotCrack = exp(-crack / 0.045) * flick;
        float warmEdge = exp(-crack / 0.16) * 0.35;
        float plateT = 0.1 + 0.16 * pl.y * pl.y * pl.y;
        float T = max(max(hotCrack * 1.08, warmEdge), plateT);
        T = mix(T, 0.95 + 0.1 * vnoise(q * 0.8 - t * 0.4), melt * 0.85);
        T *= core * mix(0.86, 1.06, smoothstep(0.2, 0.9, N.z));

        float xfl = xf + (vnoise(vec2(around * 2.6, t * 0.6)) - 0.5) * 0.035 + exp(-crack / 0.05) * 0.012;
        float molten = smoothstep(xfl + 0.005, xfl - 0.005, p.x);
        T *= mix(0.3, 1.0, molten);

        float behind = smoothstep(xfl + 0.004, xfl - 0.02, p.x) * smoothstep(xfl - 0.09, xfl - 0.02, p.x) * on * (1.0 - full);
        T = mix(T, 1.02 + 0.08 * vnoise(q * 1.3 + t), behind * 0.9);
        float fz = (p.x - xfl) / 0.012;
        float frontHeat = exp(-fz * fz) * on * (1.0 - full);
        T = max(T, (1.15 + 0.1 * sin(t * 9.0 + across * 6.0)) * frontHeat * core);

        float crust = 1.0 - smoothstep(0.55, 0.95, T);
        float dome = smoothstep(0.0, 0.25, crack);
        vec2 bump = pl.zw * dome * 0.55 + (vec2(vnoise(q * 6.0), vnoise(q * 6.0 + 9.1)) - 0.5) * 0.35;
        vec3 Nb = normalize(N + vec3(bump.x * cosS, bump.y, 0.0) * crust);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        float dif = max(dot(Nb, Lk), 0.0);
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(Nb, Hk), 0.0);
        vec3 rock = vec3(0.022, 0.019, 0.018) * (0.25 + dif * 0.9);

        rock += glow(min(T + 0.25, 1.0), c1, c2, lt) * 0.06 * warmEdge;
        float sheen = pow(nh, 90.0) * 0.22 + pow(nh, 14.0) * 0.015;
        float fres = pow(1.0 - clamp(Nb.z, 0.0, 1.0), 4.0);
        vec3 surf = rock * crust + mix(vec3(0.45, 0.44, 0.46), c2 * 0.6, 0.3) * sheen * (0.25 + 0.75 * crust) + mix(c4, c1, 0.2) * fres * 0.3;

        surf += lt * pow(nh, 140.0) * 0.5 * (1.0 - crust);
        vec3 lava = surf + glow(T, c1, c2, lt);

        lava += c1 * pow(1.0 - clamp(N.z, 0.0, 1.0), 3.0) * 0.25 * heatHere;
        col = mix(col, lava, cover);
    }

    col += c1 * exp(-max(edge, 0.0) / 0.018) * 0.12 * (1.0 - cover) * heatHere;

    if (on * (1.0 - full) > 0.001) {
        vec2 hp = vec2(xf, cy);
        vec2 dh = p - hp;
        col += mix(c2, lt, 0.4) * exp(-dot(dh, dh) / 0.006) * 0.35 * on * (1.0 - full);
    }

    if (-dc > -0.02 && -dc < 0.42) {
        vec2 gq = vec2(p.x * 30.0, p.y * 30.0 + t * 2.1);
        vec2 gg = floor(gq);
        float gh = hash12(gg);
        if (gh < 0.035) {
            vec2 gp = gg + vec2(0.5 + 0.3 * sin(t * 2.0 + gh * 140.0), hash12(gg + 2.0));
            vec2 dv = gq - gp;
            float spark = exp(-(dv.x * dv.x) / 0.0025 - (dv.y * dv.y) / (dv.y > 0.0 ? 0.09 : 0.006));
            float life = smoothstep(-0.02, 0.04, -dc) * exp(-max(-dc, 0.0) / 0.13) * heatHere;
            float tw = 0.55 + 0.45 * sin(t * (9.0 + gh * 300.0) + gh * 900.0);
            col += mix(c2, lt, 0.45) * spark * life * tw * 2.6;
        }
    }

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    if (uTouch.z < 2.4) {
        float dt1 = length(p - tp1);
        col += mix(c1, c2, 0.5) * exp(-dt1 * dt1 / 0.004) * 0.15 * exp(-uTouch.z * 1.5);
    }
    if (uPing.z < 2.4) {
        vec2 tpp = vec2((uPing.x - 0.5 * W) / W, (uPing.y - 0.5 * H) / W);
        float dp = length(p - tpp);
        float wp = (dp - uPing.z * 0.25) / 0.006;
        col += mix(c2, lt, 0.4) * (exp(-wp * wp) * 0.3 + exp(-dp * dp / 0.0012) * 0.6) * exp(-uPing.z * 2.2);
    }

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

half4 main(float2 fragCoord) {
    return half4(clamp(mainImage(fragCoord), 0.0, 1.0));
}
"""

    /** lava.agsl för OpenGL ES (Shield). */
    val LAVA_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform vec4 uView;
const vec2 uTilt = vec2(0.0, 0.0);
const vec3 uTouch = vec3(0.0, 0.0, 99.0);
const vec3 uPing = vec3(0.0, 0.0, 99.0);
const float uScroll = 0.0;

const vec4 uCharge = vec4(1.0, 0.0, 99.0, 1.0);

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm3(vec2 p) {
    float v = vnoise(p) * 0.55;
    v += vnoise(p * 2.03 + 7.1) * 0.28;
    v += vnoise(p * 4.11 + 3.7) * 0.17;
    return v;
}

vec3 glow(float T, vec3 c1, vec3 c2, vec3 lt) {
    float t2 = T * T;
    float t4 = t2 * t2;
    return c1 * t2 * 2.2 + c2 * t4 * 3.0 + lt * t4 * t4 * 5.5;
}

vec4 plates(vec2 q, float t) {
    vec2 g = floor(q);
    vec2 f = fract(q);
    float d1 = 9.0;
    float d2 = 9.0;
    vec2 r1 = vec2(0.0);
    vec2 r2 = vec2(0.0);
    float id = 0.0;
    for (int j = 0; j < 9; j++) {
        vec2 o = vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        vec2 h = hash22(g + o);
        vec2 pt = o + 0.5 + 0.38 * sin(t * (0.25 + 0.2 * h) + h * 6.2832);
        vec2 r = pt - f;
        float d = dot(r, r);
        if (d < d1) {
            d2 = d1;
            r2 = r1;
            d1 = d;
            r1 = r;
            id = h.x;
        } else if (d < d2) {
            d2 = d;
            r2 = r;
        }
    }
    float e1 = sqrt(d1);
    float e2 = sqrt(d2);

    vec2 grad = normalize(r1 / max(e1, 0.0001) - r2 / max(e2, 0.0001) + 0.0001);
    return vec4(e2 - e1, id, grad);
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float t = uTime;
    vec3 bg = lin(uBg);
    vec3 c1 = lin(uC1);
    vec3 c2 = lin(uC2);
    vec3 lt = lin(uC3);
    vec3 c4 = lin(uC4);
    vec2 tilt = clamp(uTilt, vec2(-1.0), vec2(1.0));
    vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;
    float px = uView.x / W;
    float hh = 0.5 * H / W * uView.x;

    float on = clamp(uCharge.y, 0.0, 1.0);
    float xf = mix(9.0, -0.5 + clamp(uCharge.x, 0.0, 1.0), on);
    float full = clamp(uCharge.w, 0.0, 1.0);
    float rush = on * (1.0 - full);
    float flow = t * (0.022 + 0.05 * rush);

    float sx = p.x + uScroll * 0.32 + tilt.x * 0.03;
    float a1 = sx * 2.2 + t * 0.13;
    float a2 = sx * 4.6 - t * 0.19 + 1.2;
    float cy = -0.11 - p.x * 0.30 + 0.04 * sin(a1) + 0.012 * sin(a2) + tilt.y * 0.03;
    float dcy = -0.30 + 0.088 * cos(a1) + 0.0552 * cos(a2);
    float b1 = sx * 1.5 - t * 0.11 + 0.6;
    float b2 = sx * 3.7 + t * 0.16;
    float yv = 0.0;
    float yd = 0.0;
    float tv = 0.0;
    cy += yv;
    dcy += yd / 0.052;
    float psi = b1 + tv;
    float Wd = 0.124 * (1.0 + 0.14 * sin(b2));
    float Td = 0.062;
    float cphi = sin(psi);
    float sphi = -cos(psi);
    float cosS = inversesqrt(1.0 + dcy * dcy);
    float dc = p.y - cy;
    float dcp = dc * cosS;
    float halfApp = sqrt(Wd * Wd * cphi * cphi + Td * Td * sphi * sphi);
    float edge = abs(dcp) - halfApp;

    float heatHere = mix(0.32, 1.0, smoothstep(xf + 0.16, xf - 0.1, p.x));

    vec3 col = bg + c4 * 0.25 * exp(-length(p - vec2(-0.3, hh * 0.9)) / 0.8);
    float near = exp(-max(edge, 0.0) / 0.09);
    col += c1 * 0.12 * near * heatHere + c4 * 0.35 * exp(-max(edge, 0.0) / 0.25) * heatHere;

    float above = -dc;
    if (above > -0.05 && above < 0.75) {
        vec2 sp = vec2(p.x * 2.2 + sin(p.y * 3.0 + t * 0.1) * 0.25, p.y * 2.2 + t * 0.07);
        float sm = fbm3(sp + vec2(fbm3(sp * 1.7 + t * 0.03) * 0.8, 0.0));
        float rise = smoothstep(-0.05, 0.08, above) * exp(-above / 0.32);
        float lit = exp(-max(above, 0.0) / 0.18);
        col += mix(c4, c1, lit * 0.6) * pow(sm, 2.4) * rise * (0.5 + 0.9 * lit) * heatHere;
    }

    float cover = smoothstep(1.3 * px, -1.3 * px, edge);
    if (cover > 0.0) {

        float iw = 1.0 / (Wd * Wd);
        float it = 1.0 / (Td * Td);
        float A = sphi * sphi * iw + cphi * cphi * it;
        float B = 2.0 * dcp * cphi * sphi * (iw - it);
        float C = dcp * dcp * (cphi * cphi * iw + sphi * sphi * it) - 1.0;
        float sq = sqrt(max(B * B - 4.0 * A * C, 0.0));
        float zf = (-B + sq) / (2.0 * A);
        float la = dcp * cphi + zf * sphi;
        float lb = -dcp * sphi + zf * cphi;
        float gy = la * iw * cphi - lb * it * sphi;
        float gz = la * iw * sphi + lb * it * cphi;
        vec3 N = normalize(vec3(-dcy * gy * cosS, gy * cosS, gz));

        float around = atan(lb / Td, la / Wd);
        float across = la / Wd;

        vec2 uvl = vec2((p.x - flow) * 11.0, around * 1.25);
        vec2 warp = vec2(fbm3(uvl * 0.55 + vec2(0.0, t * 0.05)), fbm3(uvl * 0.55 + vec2(5.2, -t * 0.04))) - 0.5;
        vec2 q = uvl + warp * 1.6;
        vec4 pl = plates(q, t);
        float crack = pl.x;

        float melt = smoothstep(0.52, 0.78, fbm3(vec2((p.x - flow * 1.2) * 3.2, around * 0.6) + vec2(t * 0.03, 1.3)));

        float core = 1.0 - 0.45 * across * across;
        float flick = 0.88 + 0.12 * vnoise(q * 1.7 + t * 1.3);
        float hotCrack = exp(-crack / 0.045) * flick;
        float warmEdge = exp(-crack / 0.16) * 0.35;
        float plateT = 0.1 + 0.16 * pl.y * pl.y * pl.y;
        float T = max(max(hotCrack * 1.08, warmEdge), plateT);
        T = mix(T, 0.95 + 0.1 * vnoise(q * 0.8 - t * 0.4), melt * 0.85);
        T *= core * mix(0.86, 1.06, smoothstep(0.2, 0.9, N.z));

        float xfl = xf + (vnoise(vec2(around * 2.6, t * 0.6)) - 0.5) * 0.035 + exp(-crack / 0.05) * 0.012;
        float molten = smoothstep(xfl + 0.005, xfl - 0.005, p.x);
        T *= mix(0.3, 1.0, molten);

        float behind = smoothstep(xfl + 0.004, xfl - 0.02, p.x) * smoothstep(xfl - 0.09, xfl - 0.02, p.x) * on * (1.0 - full);
        T = mix(T, 1.02 + 0.08 * vnoise(q * 1.3 + t), behind * 0.9);
        float fz = (p.x - xfl) / 0.012;
        float frontHeat = exp(-fz * fz) * on * (1.0 - full);
        T = max(T, (1.15 + 0.1 * sin(t * 9.0 + across * 6.0)) * frontHeat * core);

        float crust = 1.0 - smoothstep(0.55, 0.95, T);
        float dome = smoothstep(0.0, 0.25, crack);
        vec2 bump = pl.zw * dome * 0.55 + (vec2(vnoise(q * 6.0), vnoise(q * 6.0 + 9.1)) - 0.5) * 0.35;
        vec3 Nb = normalize(N + vec3(bump.x * cosS, bump.y, 0.0) * crust);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        float dif = max(dot(Nb, Lk), 0.0);
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(Nb, Hk), 0.0);
        vec3 rock = vec3(0.022, 0.019, 0.018) * (0.25 + dif * 0.9);

        rock += glow(min(T + 0.25, 1.0), c1, c2, lt) * 0.06 * warmEdge;
        float sheen = pow(nh, 90.0) * 0.22 + pow(nh, 14.0) * 0.015;
        float fres = pow(1.0 - clamp(Nb.z, 0.0, 1.0), 4.0);
        vec3 surf = rock * crust + mix(vec3(0.45, 0.44, 0.46), c2 * 0.6, 0.3) * sheen * (0.25 + 0.75 * crust) + mix(c4, c1, 0.2) * fres * 0.3;

        surf += lt * pow(nh, 140.0) * 0.5 * (1.0 - crust);
        vec3 lava = surf + glow(T, c1, c2, lt);

        lava += c1 * pow(1.0 - clamp(N.z, 0.0, 1.0), 3.0) * 0.25 * heatHere;
        col = mix(col, lava, cover);
    }

    col += c1 * exp(-max(edge, 0.0) / 0.018) * 0.12 * (1.0 - cover) * heatHere;

    if (on * (1.0 - full) > 0.001) {
        vec2 hp = vec2(xf, cy);
        vec2 dh = p - hp;
        col += mix(c2, lt, 0.4) * exp(-dot(dh, dh) / 0.006) * 0.35 * on * (1.0 - full);
    }

    if (-dc > -0.02 && -dc < 0.42) {
        vec2 gq = vec2(p.x * 30.0, p.y * 30.0 + t * 2.1);
        vec2 gg = floor(gq);
        float gh = hash12(gg);
        if (gh < 0.035) {
            vec2 gp = gg + vec2(0.5 + 0.3 * sin(t * 2.0 + gh * 140.0), hash12(gg + 2.0));
            vec2 dv = gq - gp;
            float spark = exp(-(dv.x * dv.x) / 0.0025 - (dv.y * dv.y) / (dv.y > 0.0 ? 0.09 : 0.006));
            float life = smoothstep(-0.02, 0.04, -dc) * exp(-max(-dc, 0.0) / 0.13) * heatHere;
            float tw = 0.55 + 0.45 * sin(t * (9.0 + gh * 300.0) + gh * 900.0);
            col += mix(c2, lt, 0.45) * spark * life * tw * 2.6;
        }
    }

    vec2 tp1 = vec2((uTouch.x - 0.5 * W) / W, (uTouch.y - 0.5 * H) / W);
    if (uTouch.z < 2.4) {
        float dt1 = length(p - tp1);
        col += mix(c1, c2, 0.5) * exp(-dt1 * dt1 / 0.004) * 0.15 * exp(-uTouch.z * 1.5);
    }
    if (uPing.z < 2.4) {
        vec2 tpp = vec2((uPing.x - 0.5 * W) / W, (uPing.y - 0.5 * H) / W);
        float dp = length(p - tpp);
        float wp = (dp - uPing.z * 0.25) / 0.006;
        col += mix(c2, lt, 0.4) * (exp(-wp * wp) * 0.3 + exp(-dp * dp / 0.0012) * 0.6) * exp(-uPing.z * 2.2);
    }

    vec3 cc = aces(max(col, vec3(0.0)) * (1.0 - 0.6 * uDim));
    cc = pow(cc, vec3(1.0 / 2.2));
    cc += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(cc, 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""
}
