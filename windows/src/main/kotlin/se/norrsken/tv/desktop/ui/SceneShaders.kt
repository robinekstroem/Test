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
                    float rimx = (db - rb * 0.9) / (rb * 0.07 + px * 0.7); float rimb = exp(-rimx * rimx);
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
                    float rimx = (db - rb * 0.9) / (rb * 0.07 + px * 0.7); float rimb = exp(-rimx * rimx);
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
    return c1 * t2 * 1.9 + c2 * t4 * 2.0 + lt * t4 * t4 * 1.6;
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
        vec2 pt = o + 0.5 + 0.3 * sin(t * (0.1 + 0.08 * h) + h * 6.2832);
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

    vec3 col = bg + c4 * 0.12 * exp(-length(p - vec2(-0.3, hh * 0.9)) / 0.8);
    float near = exp(-max(edge, 0.0) / 0.07);
    col += c1 * 0.045 * near * heatHere + c4 * 0.16 * exp(-max(edge, 0.0) / 0.22) * heatHere;

    float above = -dc;
    if (above > -0.05 && above < 0.75) {
        vec2 sp = vec2(p.x * 2.2 + sin(p.y * 3.0 + t * 0.1) * 0.25, p.y * 2.2 + t * 0.07);
        float sm = fbm3(sp + vec2(fbm3(sp * 1.7 + t * 0.03) * 0.8, 0.0));
        float rise = smoothstep(-0.05, 0.08, above) * exp(-above / 0.32);
        float lit = exp(-max(above, 0.0) / 0.18);
        col += mix(c4, c1, lit * 0.4) * pow(sm, 2.6) * rise * (0.2 + 0.35 * lit) * heatHere;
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

        vec2 uvl = vec2((p.x - flow) * 6.5, around * 0.85);
        vec2 warp = vec2(fbm3(uvl * 0.55 + vec2(0.0, t * 0.025)), fbm3(uvl * 0.55 + vec2(5.2, -t * 0.02))) - 0.5;
        vec2 q = uvl + warp * 1.6;
        vec4 pl = plates(q, t);
        float crack = pl.x;

        float melt = smoothstep(0.64, 0.86, fbm3(vec2((p.x - flow * 1.2) * 2.4, around * 0.5) + vec2(t * 0.015, 1.3)));

        float core = 1.0 - 0.45 * across * across;
        float flick = 0.9 + 0.1 * vnoise(q * 1.7 + t * 0.45);

        float alive = smoothstep(0.3, 0.72, vnoise(q * 0.45 + vec2(t * 0.03, 2.7)));
        float breathe = 0.88 + 0.12 * sin(t * 0.35 + q.x * 0.4);
        float hotCrack = exp(-crack / 0.028) * flick * mix(0.3, 1.0, alive) * breathe;
        float warmEdge = exp(-crack / 0.09) * 0.32 * mix(0.35, 1.0, alive);
        float plateT = 0.06 + 0.1 * pl.y * pl.y * pl.y;
        float T = max(max(hotCrack * 1.06, warmEdge), plateT);

        float mx = (p.x - flow * 1.6) * 9.0;
        float streak = fbm3(vec2(mx, around * 1.6 + sin(mx * 0.55) * 0.4) + vec2(0.0, t * 0.02));
        float skin = smoothstep(0.55, 0.72, fbm3(vec2(mx * 1.8, around * 2.4) + vec2(4.0, -t * 0.01)));
        float mT = 0.7 + 0.32 * streak - 0.22 * skin;
        T = mix(T, mT, melt * 0.75);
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
        vec2 bump = pl.zw * dome * 0.35 + (vec2(vnoise(q * 6.0), vnoise(q * 6.0 + 9.1)) - 0.5) * 0.12;
        vec3 Nb = normalize(N + vec3(bump.x * cosS, bump.y, 0.0) * crust);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        float dif = max(dot(Nb, Lk), 0.0);
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(Nb, Hk), 0.0);
        vec3 rock = vec3(0.016, 0.015, 0.015) * (0.25 + dif * 0.9);

        rock += glow(min(T + 0.25, 1.0), c1, c2, lt) * 0.06 * warmEdge;
        float sheen = pow(nh, 120.0) * 0.08 + pow(nh, 18.0) * 0.006;
        float fres = pow(1.0 - clamp(Nb.z, 0.0, 1.0), 4.0);
        vec3 surf = rock * crust + mix(vec3(0.45, 0.44, 0.46), c2 * 0.6, 0.3) * sheen * (0.25 + 0.75 * crust) + mix(c4, c1, 0.2) * fres * 0.12;

        surf += lt * pow(nh, 140.0) * 0.25 * (1.0 - crust);
        vec3 lava = surf + glow(T, c1, c2, lt);

        lava += c1 * pow(1.0 - clamp(N.z, 0.0, 1.0), 3.0) * 0.035 * heatHere;
        col = mix(col, lava, cover);
    }

    col += c1 * exp(-max(edge, 0.0) / 0.015) * 0.025 * (1.0 - cover) * heatHere;

    if (on * (1.0 - full) > 0.001) {
        vec2 hp = vec2(xf, cy);
        vec2 dh = p - hp;
        col += mix(c2, lt, 0.4) * exp(-dot(dh, dh) / 0.006) * 0.35 * on * (1.0 - full);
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
    return c1 * t2 * 1.9 + c2 * t4 * 2.0 + lt * t4 * t4 * 1.6;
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
        vec2 pt = o + 0.5 + 0.3 * sin(t * (0.1 + 0.08 * h) + h * 6.2832);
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

    vec3 col = bg + c4 * 0.12 * exp(-length(p - vec2(-0.3, hh * 0.9)) / 0.8);
    float near = exp(-max(edge, 0.0) / 0.07);
    col += c1 * 0.045 * near * heatHere + c4 * 0.16 * exp(-max(edge, 0.0) / 0.22) * heatHere;

    float above = -dc;
    if (above > -0.05 && above < 0.75) {
        vec2 sp = vec2(p.x * 2.2 + sin(p.y * 3.0 + t * 0.1) * 0.25, p.y * 2.2 + t * 0.07);
        float sm = fbm3(sp + vec2(fbm3(sp * 1.7 + t * 0.03) * 0.8, 0.0));
        float rise = smoothstep(-0.05, 0.08, above) * exp(-above / 0.32);
        float lit = exp(-max(above, 0.0) / 0.18);
        col += mix(c4, c1, lit * 0.4) * pow(sm, 2.6) * rise * (0.2 + 0.35 * lit) * heatHere;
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

        vec2 uvl = vec2((p.x - flow) * 6.5, around * 0.85);
        vec2 warp = vec2(fbm3(uvl * 0.55 + vec2(0.0, t * 0.025)), fbm3(uvl * 0.55 + vec2(5.2, -t * 0.02))) - 0.5;
        vec2 q = uvl + warp * 1.6;
        vec4 pl = plates(q, t);
        float crack = pl.x;

        float melt = smoothstep(0.64, 0.86, fbm3(vec2((p.x - flow * 1.2) * 2.4, around * 0.5) + vec2(t * 0.015, 1.3)));

        float core = 1.0 - 0.45 * across * across;
        float flick = 0.9 + 0.1 * vnoise(q * 1.7 + t * 0.45);

        float alive = smoothstep(0.3, 0.72, vnoise(q * 0.45 + vec2(t * 0.03, 2.7)));
        float breathe = 0.88 + 0.12 * sin(t * 0.35 + q.x * 0.4);
        float hotCrack = exp(-crack / 0.028) * flick * mix(0.3, 1.0, alive) * breathe;
        float warmEdge = exp(-crack / 0.09) * 0.32 * mix(0.35, 1.0, alive);
        float plateT = 0.06 + 0.1 * pl.y * pl.y * pl.y;
        float T = max(max(hotCrack * 1.06, warmEdge), plateT);

        float mx = (p.x - flow * 1.6) * 9.0;
        float streak = fbm3(vec2(mx, around * 1.6 + sin(mx * 0.55) * 0.4) + vec2(0.0, t * 0.02));
        float skin = smoothstep(0.55, 0.72, fbm3(vec2(mx * 1.8, around * 2.4) + vec2(4.0, -t * 0.01)));
        float mT = 0.7 + 0.32 * streak - 0.22 * skin;
        T = mix(T, mT, melt * 0.75);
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
        vec2 bump = pl.zw * dome * 0.35 + (vec2(vnoise(q * 6.0), vnoise(q * 6.0 + 9.1)) - 0.5) * 0.12;
        vec3 Nb = normalize(N + vec3(bump.x * cosS, bump.y, 0.0) * crust);
        vec3 Lk = normalize(vec3(-0.35, -0.75, 0.56));
        float dif = max(dot(Nb, Lk), 0.0);
        vec3 Hk = normalize(Lk + vec3(0.0, 0.0, 1.0));
        float nh = max(dot(Nb, Hk), 0.0);
        vec3 rock = vec3(0.016, 0.015, 0.015) * (0.25 + dif * 0.9);

        rock += glow(min(T + 0.25, 1.0), c1, c2, lt) * 0.06 * warmEdge;
        float sheen = pow(nh, 120.0) * 0.08 + pow(nh, 18.0) * 0.006;
        float fres = pow(1.0 - clamp(Nb.z, 0.0, 1.0), 4.0);
        vec3 surf = rock * crust + mix(vec3(0.45, 0.44, 0.46), c2 * 0.6, 0.3) * sheen * (0.25 + 0.75 * crust) + mix(c4, c1, 0.2) * fres * 0.12;

        surf += lt * pow(nh, 140.0) * 0.25 * (1.0 - crust);
        vec3 lava = surf + glow(T, c1, c2, lt);

        lava += c1 * pow(1.0 - clamp(N.z, 0.0, 1.0), 3.0) * 0.035 * heatHere;
        col = mix(col, lava, cover);
    }

    col += c1 * exp(-max(edge, 0.0) / 0.015) * 0.025 * (1.0 - cover) * heatHere;

    if (on * (1.0 - full) > 0.001) {
        vec2 hp = vec2(xf, cy);
        vec2 dh = p - hp;
        col += mix(c2, lt, 0.4) * exp(-dot(dh, dh) / 0.006) * 0.35 * on * (1.0 - full);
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

    /** gnistor.agsl för Skia (Windows). */
    val GNISTOR_SKSL: String = """
uniform float2 uRes;
uniform float uTime;

uniform float4 uFire;

uniform float uSlow;

uniform float uAmount;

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

float vnoise(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash12(vec2(i, 1.7)), hash12(vec2(i + 1.0, 1.7)), u);
}

vec3 ember(float cool) {
    vec3 hot = vec3(1.0, 0.86, 0.58);
    vec3 warm = vec3(1.0, 0.48, 0.12);
    vec3 red = vec3(0.75, 0.16, 0.03);
    return cool < 0.5 ? mix(hot, warm, cool * 2.0) : mix(warm, red, cool * 2.0 - 1.0);
}

vec3 sparks(vec2 q, float t, float cs, float v, float size, float density, float seed, vec2 base, float halfW, float reach, float px) {
    vec3 col = vec3(0.0);
    vec2 g = vec2(q.x, q.y + t * v) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + seed);
        if (h < density) {
            vec2 r = hash22(cell * 1.31 + seed);
            float ph = r.x * 6.2832;

            float sway = 0.32 * sin(t * (0.7 + 0.6 * r.y) + ph) + 0.08 * sin(t * (3.1 + 2.0 * r.x) + ph * 3.0);
            vec2 pc = vec2(cell.x + 0.5 + sway, cell.y + 0.3 + 0.4 * r.y);
            vec2 ps = vec2(pc.x * cs, pc.y * cs - t * v);

            float rise = (base.y - ps.y) / reach;

            ps.x += (r.x - 0.5) * 0.5 * max(rise, 0.0) * reach;
            float life = 0.5 + 0.5 * fract(h * 17.3);

            float side = abs(ps.x - base.x) / (halfW * (1.0 + max(rise, 0.0) * 1.4));

            float born = t - rise * reach / v;
            float burst = 0.3 + 0.7 * smoothstep(0.35, 0.7, vnoise(born * 0.55 + seed));
            if (rise > -0.04 && rise < life && side < 1.0 && burst > 0.0) {
                float fade = smoothstep(-0.04, 0.03, rise) * pow(1.0 - rise / life, 0.8) * smoothstep(1.0, 0.7, side) * burst;
                float tw = 0.65 + 0.35 * sin(t * (11.0 + 9.0 * r.x) + ph * 5.0);
                vec2 d = (q - ps) / px;

                d.y /= 1.0 + v * 7.0;
                float d2 = dot(d, d);
                float core = exp(-d2 / (size * size));
                float halo = exp(-sqrt(d2) / (size * 3.6)) * 0.3;

                col += ember(pow(max(rise, 0.0) / life, 1.6)) * (core * 2.4 + halo) * fade * tw;
            }
        }
    }
    return col;
}

vec4 pops(vec2 q, float t, vec2 base, float halfW, float px) {
    vec3 col = vec3(0.0);
    float flash = 0.0;
    float period = 6.0;
    float slot = floor(t / period);
    for (int s = 0; s < 2; s++) {
        float k = slot - float(s);
        vec2 r = hash22(vec2(k, 7.7));
        float t0 = k * period + r.x * (period - 2.0);
        float age = t - t0;

        if (hash12(vec2(k, 3.3)) < 0.5 && age > 0.0 && age < 3.0) {
            flash = max(flash, exp(-age * 7.0));
            vec2 p0 = vec2(base.x + (r.y - 0.5) * 1.2 * halfW, base.y + 0.1);
            for (int i = 0; i < 14; i++) {
                vec2 h = hash22(vec2(k * 13.0 + float(i), 2.9));
                float life = 0.9 + 1.6 * fract(h.x * 7.13 + h.y);

                float a = age - 0.14 * fract(h.y * 5.31 + h.x);
                if (a > 0.0 && a < life) {

                    float ang = (h.x - 0.5) * 2.2 * (0.4 + 0.6 * h.y);
                    float speed = 0.3 + 0.5 * fract(h.y * 3.7);
                    vec2 v = vec2(sin(ang), -cos(ang)) * speed;
                    float e = (1.0 - exp(-2.2 * a)) / 2.2;
                    vec2 p = p0 + (h - 0.5) * 0.014 + v * e + vec2(0.04 * sin(a * 2.0 + h.x * 9.0), -0.07 * a * a);
                    float cool = a / life;
                    float fade = smoothstep(0.0, 0.05, a) * pow(1.0 - cool, 0.7);
                    vec2 d = (q - p) / px;

                    float fast = exp(-2.2 * a);
                    d.y /= 1.0 + 6.0 * fast * speed;
                    float d2 = dot(d, d);
                    float size = 1.9 + 1.5 * h.y;
                    float core = exp(-d2 / (size * size));
                    float halo = exp(-sqrt(d2) / (size * 4.0)) * 0.22;
                    col += ember(pow(cool, 1.3)) * (core * 2.7 + halo) * fade;
                }
            }
        }
    }
    return vec4(col, flash);
}

vec3 bokeh(vec2 q, float t, float aspect, float px) {
    vec3 col = vec3(0.0);
    float cs = 0.21;
    vec2 g = vec2(q.x + t * 0.004, q.y + t * 0.018) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + 91.7);
        if (h < 0.16) {
            vec2 r = hash22(cell * 1.7 + 4.2);
            vec2 pc = cell + vec2(0.5 + 0.3 * sin(t * 0.21 + r.x * 6.2832), 0.5 + 0.3 * cos(t * 0.17 + r.y * 6.2832));
            vec2 ps = vec2(pc.x * cs - t * 0.004, pc.y * cs - t * 0.018);
            float rad = (10.0 + 18.0 * r.y) * px;
            float d = length(q - ps);
            float disc = smoothstep(rad, rad * 0.82, d);
            float rim = smoothstep(rad * 0.55, rad * 0.95, d) * disc;

            float where = smoothstep(1.0, 0.45, q.y) * (0.45 + 0.55 * smoothstep(0.08, 0.35, abs(q.x / aspect - 0.5)));
            float pulse = 0.5 + 0.5 * sin(t * (0.25 + 0.2 * r.x) + h * 40.0);
            col += vec3(1.0, 0.55, 0.2) * (disc * 0.05 + rim * 0.05) * where * pulse;
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float aspect = W / H;
    float px = 1.0 / H;

    float t = uTime * uSlow;
    vec2 q = fc / H;
    vec2 base = vec2((uFire.x + uFire.y) * 0.5 * aspect, uFire.z);
    float halfW = max((uFire.y - uFire.x) * 0.5 * aspect, 0.02);
    float reach = max(uFire.w, 0.05);

    vec3 col = vec3(0.0);

    col += sparks(q, t, 0.05, 0.42, 1.5, 0.2, 3.1, base, halfW * 0.8, reach, px);
    col += sparks(q, t + 7.0, 0.075, 0.31, 2.1, 0.16, 17.9, base, halfW * 0.9, reach * 0.85, px);
    col += sparks(q, t + 13.0, 0.11, 0.22, 2.8, 0.12, 41.3, base, halfW, reach * 0.7, px) * 0.85;
    col += bokeh(q, t, aspect, px);
    vec4 pop = pops(q, t, base, halfW, px);
    col += pop.rgb;

    float breathe = 0.7 + 0.3 * (0.6 * vnoise(t * 0.9) + 0.4 * vnoise(t * 2.3 + 5.0)) + 0.8 * pop.a;
    vec2 dg = (q - vec2(base.x, base.y + 0.06)) / vec2(halfW * 2.4 + 0.25, 0.55);
    col += vec3(1.0, 0.42, 0.1) * 0.05 * exp(-dot(dg, dg)) * breathe;

    float lift = max(col.r, max(col.g, col.b));
    col += (hash12(fc + fract(uTime * 7.0) * 61.0) - 0.5) / 255.0 * min(lift * 40.0, 1.0);
    return vec4(max(col * uAmount, vec3(0.0)), 0.0);
}

half4 main(float2 fragCoord) {
    return half4(mainImage(fragCoord));
}
"""

    /** gnistor.agsl för OpenGL ES (Shield). */
    val GNISTOR_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;

uniform vec4 uFire;

uniform float uSlow;

uniform float uAmount;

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

float vnoise(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash12(vec2(i, 1.7)), hash12(vec2(i + 1.0, 1.7)), u);
}

vec3 ember(float cool) {
    vec3 hot = vec3(1.0, 0.86, 0.58);
    vec3 warm = vec3(1.0, 0.48, 0.12);
    vec3 red = vec3(0.75, 0.16, 0.03);
    return cool < 0.5 ? mix(hot, warm, cool * 2.0) : mix(warm, red, cool * 2.0 - 1.0);
}

vec3 sparks(vec2 q, float t, float cs, float v, float size, float density, float seed, vec2 base, float halfW, float reach, float px) {
    vec3 col = vec3(0.0);
    vec2 g = vec2(q.x, q.y + t * v) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + seed);
        if (h < density) {
            vec2 r = hash22(cell * 1.31 + seed);
            float ph = r.x * 6.2832;

            float sway = 0.32 * sin(t * (0.7 + 0.6 * r.y) + ph) + 0.08 * sin(t * (3.1 + 2.0 * r.x) + ph * 3.0);
            vec2 pc = vec2(cell.x + 0.5 + sway, cell.y + 0.3 + 0.4 * r.y);
            vec2 ps = vec2(pc.x * cs, pc.y * cs - t * v);

            float rise = (base.y - ps.y) / reach;

            ps.x += (r.x - 0.5) * 0.5 * max(rise, 0.0) * reach;
            float life = 0.5 + 0.5 * fract(h * 17.3);

            float side = abs(ps.x - base.x) / (halfW * (1.0 + max(rise, 0.0) * 1.4));

            float born = t - rise * reach / v;
            float burst = 0.3 + 0.7 * smoothstep(0.35, 0.7, vnoise(born * 0.55 + seed));
            if (rise > -0.04 && rise < life && side < 1.0 && burst > 0.0) {
                float fade = smoothstep(-0.04, 0.03, rise) * pow(1.0 - rise / life, 0.8) * smoothstep(1.0, 0.7, side) * burst;
                float tw = 0.65 + 0.35 * sin(t * (11.0 + 9.0 * r.x) + ph * 5.0);
                vec2 d = (q - ps) / px;

                d.y /= 1.0 + v * 7.0;
                float d2 = dot(d, d);
                float core = exp(-d2 / (size * size));
                float halo = exp(-sqrt(d2) / (size * 3.6)) * 0.3;

                col += ember(pow(max(rise, 0.0) / life, 1.6)) * (core * 2.4 + halo) * fade * tw;
            }
        }
    }
    return col;
}

vec4 pops(vec2 q, float t, vec2 base, float halfW, float px) {
    vec3 col = vec3(0.0);
    float flash = 0.0;
    float period = 6.0;
    float slot = floor(t / period);
    for (int s = 0; s < 2; s++) {
        float k = slot - float(s);
        vec2 r = hash22(vec2(k, 7.7));
        float t0 = k * period + r.x * (period - 2.0);
        float age = t - t0;

        if (hash12(vec2(k, 3.3)) < 0.5 && age > 0.0 && age < 3.0) {
            flash = max(flash, exp(-age * 7.0));
            vec2 p0 = vec2(base.x + (r.y - 0.5) * 1.2 * halfW, base.y + 0.1);
            for (int i = 0; i < 14; i++) {
                vec2 h = hash22(vec2(k * 13.0 + float(i), 2.9));
                float life = 0.9 + 1.6 * fract(h.x * 7.13 + h.y);

                float a = age - 0.14 * fract(h.y * 5.31 + h.x);
                if (a > 0.0 && a < life) {

                    float ang = (h.x - 0.5) * 2.2 * (0.4 + 0.6 * h.y);
                    float speed = 0.3 + 0.5 * fract(h.y * 3.7);
                    vec2 v = vec2(sin(ang), -cos(ang)) * speed;
                    float e = (1.0 - exp(-2.2 * a)) / 2.2;
                    vec2 p = p0 + (h - 0.5) * 0.014 + v * e + vec2(0.04 * sin(a * 2.0 + h.x * 9.0), -0.07 * a * a);
                    float cool = a / life;
                    float fade = smoothstep(0.0, 0.05, a) * pow(1.0 - cool, 0.7);
                    vec2 d = (q - p) / px;

                    float fast = exp(-2.2 * a);
                    d.y /= 1.0 + 6.0 * fast * speed;
                    float d2 = dot(d, d);
                    float size = 1.9 + 1.5 * h.y;
                    float core = exp(-d2 / (size * size));
                    float halo = exp(-sqrt(d2) / (size * 4.0)) * 0.22;
                    col += ember(pow(cool, 1.3)) * (core * 2.7 + halo) * fade;
                }
            }
        }
    }
    return vec4(col, flash);
}

vec3 bokeh(vec2 q, float t, float aspect, float px) {
    vec3 col = vec3(0.0);
    float cs = 0.21;
    vec2 g = vec2(q.x + t * 0.004, q.y + t * 0.018) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + 91.7);
        if (h < 0.16) {
            vec2 r = hash22(cell * 1.7 + 4.2);
            vec2 pc = cell + vec2(0.5 + 0.3 * sin(t * 0.21 + r.x * 6.2832), 0.5 + 0.3 * cos(t * 0.17 + r.y * 6.2832));
            vec2 ps = vec2(pc.x * cs - t * 0.004, pc.y * cs - t * 0.018);
            float rad = (10.0 + 18.0 * r.y) * px;
            float d = length(q - ps);
            float disc = smoothstep(rad, rad * 0.82, d);
            float rim = smoothstep(rad * 0.55, rad * 0.95, d) * disc;

            float where = smoothstep(1.0, 0.45, q.y) * (0.45 + 0.55 * smoothstep(0.08, 0.35, abs(q.x / aspect - 0.5)));
            float pulse = 0.5 + 0.5 * sin(t * (0.25 + 0.2 * r.x) + h * 40.0);
            col += vec3(1.0, 0.55, 0.2) * (disc * 0.05 + rim * 0.05) * where * pulse;
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float W = uRes.x;
    float H = uRes.y;
    float aspect = W / H;
    float px = 1.0 / H;

    float t = uTime * uSlow;
    vec2 q = fc / H;
    vec2 base = vec2((uFire.x + uFire.y) * 0.5 * aspect, uFire.z);
    float halfW = max((uFire.y - uFire.x) * 0.5 * aspect, 0.02);
    float reach = max(uFire.w, 0.05);

    vec3 col = vec3(0.0);

    col += sparks(q, t, 0.05, 0.42, 1.5, 0.2, 3.1, base, halfW * 0.8, reach, px);
    col += sparks(q, t + 7.0, 0.075, 0.31, 2.1, 0.16, 17.9, base, halfW * 0.9, reach * 0.85, px);
    col += sparks(q, t + 13.0, 0.11, 0.22, 2.8, 0.12, 41.3, base, halfW, reach * 0.7, px) * 0.85;
    col += bokeh(q, t, aspect, px);
    vec4 pop = pops(q, t, base, halfW, px);
    col += pop.rgb;

    float breathe = 0.7 + 0.3 * (0.6 * vnoise(t * 0.9) + 0.4 * vnoise(t * 2.3 + 5.0)) + 0.8 * pop.a;
    vec2 dg = (q - vec2(base.x, base.y + 0.06)) / vec2(halfW * 2.4 + 0.25, 0.55);
    col += vec3(1.0, 0.42, 0.1) * 0.05 * exp(-dot(dg, dg)) * breathe;

    float lift = max(col.r, max(col.g, col.b));
    col += (hash12(fc + fract(uTime * 7.0) * 61.0) - 0.5) / 255.0 * min(lift * 40.0, 1.0);
    return vec4(max(col * uAmount, vec3(0.0)), 0.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** levande.agsl för Skia (Windows). */
    val LEVANDE_SKSL: String = """
uniform float2 uRes;
uniform float uTime;
uniform float2 uImgSize;

uniform float3 uSky;
uniform float uSkyAmount;
uniform float uDim;
uniform shader uImage;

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

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += vnoise(p) * a;
        p = p * 2.03 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

vec3 img(vec2 p) {
    return uImage.eval(p).rgb;
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

float birds(vec2 fc, float t, float W, float H) {
    float ink = 0.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float period = 38.0 + 17.0 * fi;
        float ph = fract(t / period + fi * 0.37);

        float run = ph * 2.0;
        if (run < 1.0) {
            float y = H * (0.1 + 0.17 * hash12(vec2(fi, floor(t / period + fi * 0.37)))) + sin(t * 0.9 + fi) * H * 0.012;
            vec2 c = vec2(mix(-0.06, 1.06, run) * W, y);
            float span = H * (0.0085 + 0.003 * fi);
            float flap = sin(t * (5.5 + fi) + fi * 2.0);
            vec2 d = (fc - c) / span;
            vec2 tipL = vec2(-1.0, -0.15 - 0.55 * flap);
            vec2 tipR = vec2(1.0, -0.15 - 0.55 * flap);
            vec2 mid = vec2(0.0, 0.18);
            float dist = min(segment(d, mid, tipL), segment(d, mid, tipR)) * span;
            ink = max(ink, smoothstep(1.4, 0.4, dist));
        }
    }
    return ink;
}

vec3 motes(vec2 fc, float t, float H) {
    vec3 col = vec3(0.0);
    vec2 q = fc / H;
    float cs = 0.09;
    vec2 g = vec2(q.x - t * 0.006, q.y + t * 0.004) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + 5.3);
        if (h < 0.22) {
            vec2 r = hash22(cell * 1.9 + 2.1);
            vec2 pc = cell + vec2(0.5 + 0.35 * sin(t * 0.31 + r.x * 6.2832), 0.5 + 0.35 * cos(t * 0.23 + r.y * 6.2832));
            vec2 ps = vec2(pc.x * cs + t * 0.006, pc.y * cs - t * 0.004);
            float d = length(q - ps) * H;
            float tw = 0.5 + 0.5 * sin(t * (0.8 + r.y) + h * 50.0);
            col += vec3(1.0, 0.95, 0.82) * exp(-d * d / 2.2) * 0.22 * tw * tw;
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float t = uTime;
    float W = uRes.x;
    float H = uRes.y;
    vec2 off = vec2(0.0);
    vec2 ip;
    float outside = 0.0;
    float sc = 1.0;
    if (uImgSize.x / uImgSize.y > W / H * 1.02) {

        float s = W / uImgSize.x;
        sc = s;
        float hImg = uImgSize.y * s;
        float y0 = uSkyAmount > 0.5 ? H - hImg : (H - hImg) * 0.5;
        ip = vec2(fc.x / s, (fc.y - y0) / s);
        outside = max(-ip.y, ip.y - uImgSize.y) * s;
    } else {

        float s = max(W / uImgSize.x, H / uImgSize.y) * 1.035;
        sc = s;
        vec2 slack = max(uImgSize - uRes / s, vec2(0.0));
        float period = max(80.0, max(slack.x, slack.y) / 9.0);
        float ph = 0.5 - 0.5 * cos(t * 6.2832 / period);
        float phy = 0.5 + 0.5 * sin(t * 6.2832 / (period * 1.37) + 1.1);
        off = slack * vec2(ph, phy);
        ip = off + fc / s;
    }
    vec2 uv = ip / uImgSize;

    vec3 col = img(ip);

    col *= exp(-max(outside, 0.0) / H * 9.0 * (1.0 - uSkyAmount));
    float sky = (1.0 - smoothstep(0.035, 0.11, length(col - uSky))) * uSkyAmount;

    float green = smoothstep(0.015, 0.07, col.g - max(col.r, col.b) * 0.95) * smoothstep(0.5, 0.7, uv.y) * (1.0 - sky);
    if (green > 0.001) {
        float gust = vnoise(vec2(ip.x * 0.0012 - t * 0.12, 3.1));
        float wave = sin(ip.x * 0.009 - t * 1.1 + 2.5 * vnoise(ip * 0.003 + vec2(t * 0.05, 0.0)));
        col *= 1.0 + (0.05 + 0.07 * gust) * wave * green;
        col += vec3(0.03, 0.035, 0.0) * max(wave, 0.0) * gust * green;
    }

    if (sky > 0.001) {

        float h = uv.y;
        vec3 sk = uSky * mix(0.84, 1.07, smoothstep(0.0, 0.75, h)) + vec3(0.05, 0.055, 0.045) * smoothstep(0.3, 0.8, h);

        vec2 cp = (fc + off * sc * 0.4) / H + vec2(-t * 0.004, 0.0);
        vec2 cq = cp * vec2(1.25, 2.6);
        float c = fbm(cq + vec2(0.0, 2.3));
        float high = smoothstep(0.85, 0.1, fc.y / H);
        float cover = smoothstep(0.61 - 0.06 * high, 0.7 - 0.05 * high, c) * smoothstep(0.78, 0.18, h) * (0.35 + 0.65 * high);

        float top = fbm(cq + vec2(0.0, 2.3) - vec2(0.0, 0.07));
        vec3 cloud = mix(vec3(0.7, 0.77, 0.85), vec3(1.0, 0.995, 0.98), smoothstep(0.42, 0.72, top));
        sk = mix(sk, cloud, cover * 0.86);
        float ink = birds(fc, t, W, H);
        sk = mix(sk, vec3(0.08, 0.1, 0.13), ink * 0.85);
        col = mix(col, sk, sky);
    }

    vec2 sp = vec2(fc.x - W * 0.88, fc.y + H * 0.14) / H;
    col += vec3(1.0, 0.92, 0.75) * exp(-dot(sp, sp) / 0.2) * (0.13 + 0.02 * sin(t * 0.37));
    col += motes(fc, t, H);

    col *= 1.0 - 0.55 * uDim;
    col += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(clamp(col, 0.0, 1.0), 1.0);
}

half4 main(float2 fragCoord) {
    return half4(mainImage(fragCoord));
}
"""

    /** levande.agsl för OpenGL ES (Shield). */
    val LEVANDE_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;
uniform vec2 uImgSize;

uniform vec3 uSky;
uniform float uSkyAmount;
uniform float uDim;
uniform sampler2D uImage;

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

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += vnoise(p) * a;
        p = p * 2.03 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

vec3 img(vec2 p) {
    return texture(uImage, (p) / uImgSize).rgb;
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

float birds(vec2 fc, float t, float W, float H) {
    float ink = 0.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float period = 38.0 + 17.0 * fi;
        float ph = fract(t / period + fi * 0.37);

        float run = ph * 2.0;
        if (run < 1.0) {
            float y = H * (0.1 + 0.17 * hash12(vec2(fi, floor(t / period + fi * 0.37)))) + sin(t * 0.9 + fi) * H * 0.012;
            vec2 c = vec2(mix(-0.06, 1.06, run) * W, y);
            float span = H * (0.0085 + 0.003 * fi);
            float flap = sin(t * (5.5 + fi) + fi * 2.0);
            vec2 d = (fc - c) / span;
            vec2 tipL = vec2(-1.0, -0.15 - 0.55 * flap);
            vec2 tipR = vec2(1.0, -0.15 - 0.55 * flap);
            vec2 mid = vec2(0.0, 0.18);
            float dist = min(segment(d, mid, tipL), segment(d, mid, tipR)) * span;
            ink = max(ink, smoothstep(1.4, 0.4, dist));
        }
    }
    return ink;
}

vec3 motes(vec2 fc, float t, float H) {
    vec3 col = vec3(0.0);
    vec2 q = fc / H;
    float cs = 0.09;
    vec2 g = vec2(q.x - t * 0.006, q.y + t * 0.004) / cs;
    vec2 gi = floor(g);
    for (int j = 0; j < 9; j++) {
        vec2 cell = gi + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
        float h = hash12(cell + 5.3);
        if (h < 0.22) {
            vec2 r = hash22(cell * 1.9 + 2.1);
            vec2 pc = cell + vec2(0.5 + 0.35 * sin(t * 0.31 + r.x * 6.2832), 0.5 + 0.35 * cos(t * 0.23 + r.y * 6.2832));
            vec2 ps = vec2(pc.x * cs + t * 0.006, pc.y * cs - t * 0.004);
            float d = length(q - ps) * H;
            float tw = 0.5 + 0.5 * sin(t * (0.8 + r.y) + h * 50.0);
            col += vec3(1.0, 0.95, 0.82) * exp(-d * d / 2.2) * 0.22 * tw * tw;
        }
    }
    return col;
}

vec4 mainImage(vec2 fc) {
    float t = uTime;
    float W = uRes.x;
    float H = uRes.y;
    vec2 off = vec2(0.0);
    vec2 ip;
    float outside = 0.0;
    float sc = 1.0;
    if (uImgSize.x / uImgSize.y > W / H * 1.02) {

        float s = W / uImgSize.x;
        sc = s;
        float hImg = uImgSize.y * s;
        float y0 = uSkyAmount > 0.5 ? H - hImg : (H - hImg) * 0.5;
        ip = vec2(fc.x / s, (fc.y - y0) / s);
        outside = max(-ip.y, ip.y - uImgSize.y) * s;
    } else {

        float s = max(W / uImgSize.x, H / uImgSize.y) * 1.035;
        sc = s;
        vec2 slack = max(uImgSize - uRes / s, vec2(0.0));
        float period = max(80.0, max(slack.x, slack.y) / 9.0);
        float ph = 0.5 - 0.5 * cos(t * 6.2832 / period);
        float phy = 0.5 + 0.5 * sin(t * 6.2832 / (period * 1.37) + 1.1);
        off = slack * vec2(ph, phy);
        ip = off + fc / s;
    }
    vec2 uv = ip / uImgSize;

    vec3 col = img(ip);

    col *= exp(-max(outside, 0.0) / H * 9.0 * (1.0 - uSkyAmount));
    float sky = (1.0 - smoothstep(0.035, 0.11, length(col - uSky))) * uSkyAmount;

    float green = smoothstep(0.015, 0.07, col.g - max(col.r, col.b) * 0.95) * smoothstep(0.5, 0.7, uv.y) * (1.0 - sky);
    if (green > 0.001) {
        float gust = vnoise(vec2(ip.x * 0.0012 - t * 0.12, 3.1));
        float wave = sin(ip.x * 0.009 - t * 1.1 + 2.5 * vnoise(ip * 0.003 + vec2(t * 0.05, 0.0)));
        col *= 1.0 + (0.05 + 0.07 * gust) * wave * green;
        col += vec3(0.03, 0.035, 0.0) * max(wave, 0.0) * gust * green;
    }

    if (sky > 0.001) {

        float h = uv.y;
        vec3 sk = uSky * mix(0.84, 1.07, smoothstep(0.0, 0.75, h)) + vec3(0.05, 0.055, 0.045) * smoothstep(0.3, 0.8, h);

        vec2 cp = (fc + off * sc * 0.4) / H + vec2(-t * 0.004, 0.0);
        vec2 cq = cp * vec2(1.25, 2.6);
        float c = fbm(cq + vec2(0.0, 2.3));
        float high = smoothstep(0.85, 0.1, fc.y / H);
        float cover = smoothstep(0.61 - 0.06 * high, 0.7 - 0.05 * high, c) * smoothstep(0.78, 0.18, h) * (0.35 + 0.65 * high);

        float top = fbm(cq + vec2(0.0, 2.3) - vec2(0.0, 0.07));
        vec3 cloud = mix(vec3(0.7, 0.77, 0.85), vec3(1.0, 0.995, 0.98), smoothstep(0.42, 0.72, top));
        sk = mix(sk, cloud, cover * 0.86);
        float ink = birds(fc, t, W, H);
        sk = mix(sk, vec3(0.08, 0.1, 0.13), ink * 0.85);
        col = mix(col, sk, sky);
    }

    vec2 sp = vec2(fc.x - W * 0.88, fc.y + H * 0.14) / H;
    col += vec3(1.0, 0.92, 0.75) * exp(-dot(sp, sp) / 0.2) * (0.13 + 0.02 * sin(t * 0.37));
    col += motes(fc, t, H);

    col *= 1.0 - 0.55 * uDim;
    col += (hash12(fc + fract(t * 7.0) * 61.0) - 0.5) / 255.0;
    return vec4(clamp(col, 0.0, 1.0), 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** stadion.agsl för Skia (Windows). */
    val STADION_SKSL: String = """
uniform float2 uRes;
uniform float uTime;

uniform float uIgnite;

uniform float uAmount;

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

float ignite(float t) {
    if (t <= 0.0) return 0.0;
    if (t < 0.30) return mix(0.0, 0.85, t / 0.30);
    if (t < 0.50) return mix(0.85, 0.12, (t - 0.30) / 0.20);
    if (t < 0.80) return mix(0.12, 1.0, (t - 0.50) / 0.30);
    if (t < 1.00) return mix(1.0, 0.40, (t - 0.80) / 0.20);
    if (t < 1.30) return mix(0.40, 1.0, (t - 1.00) / 0.30);
    return 1.0;
}

float flashCurve(float f) {
    if (f < 0.94) return 0.0;
    if (f < 0.95) return (f - 0.94) / 0.01;
    if (f < 0.965) return mix(1.0, 0.25, (f - 0.95) / 0.015);
    if (f < 0.98) return mix(0.25, 0.85, (f - 0.965) / 0.015);
    return mix(0.85, 0.0, (f - 0.98) / 0.02);
}

vec4 beam(vec2 p, vec2 pivot, float ang, float strength, float seed, float t) {
    vec2 dir = vec2(-sin(ang), cos(ang));
    vec2 nrm = vec2(cos(ang), sin(ang));
    vec2 d = p - pivot;
    float s = dot(d, dir);
    float u = dot(d, nrm);

    float hw = 78.0 + 0.075 * max(s, 0.0);
    float edge = 1.0 - smoothstep(hw - 46.0, hw + 46.0, abs(u));
    float core = exp(-u * u / (hw * hw * 0.28));
    float across = edge * (0.62 + 0.38 * core);

    float along = clamp(1.0 - s / 1100.0, 0.0, 1.0);
    along = along * along * (3.0 - 2.0 * along) * smoothstep(-20.0, 90.0, s);
    float light = across * along * strength;

    float dust = 0.0;
    float cs = 58.0;
    float v = 14.0 + 4.0 * seed;
    vec2 g = vec2(u, s + t * v) / cs;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h < 0.42) {
        vec2 r = hash22(gi * 1.37 + seed * 5.0);
        float sway = 6.0 * sin(t * (0.3 + 0.25 * r.y) + r.x * 6.2832);
        vec2 c = vec2((gi.x + 0.18 + 0.64 * r.x) * cs + sway, (gi.y + 0.18 + 0.64 * r.y) * cs - t * v);
        vec2 dd = vec2(u, s) - c;
        float rad = 0.9 + 1.5 * fract(h * 13.7);
        float dot1 = exp(-dot(dd, dd) / (rad * rad));
        float tw = 0.55 + 0.45 * sin(t * (0.8 + 0.9 * r.x) + h * 40.0);

        float mask = smoothstep(0.0, 160.0, s) * (1.0 - smoothstep(560.0, 980.0, s));
        dust = dot1 * (0.35 + 0.3 * fract(h * 7.1)) * tw * mask * edge;
    }
    return vec4(vec3(0.88, 0.92, 1.0) * light, dust);
}

vec3 lamp(vec2 p, vec2 c) {
    vec2 d = (p - c) / vec2(1.0, 0.72);
    float r2 = dot(d, d);
    float core = exp(-r2 / (16.0 * 16.0));
    float halo = exp(-r2 / (58.0 * 58.0));
    return vec3(1.0) * core * 0.55 + vec3(0.78, 0.86, 1.0) * halo * 0.22;
}

vec4 mainImage(vec2 fc) {
    float k = 1080.0 / uRes.y;
    vec2 p = fc * k;
    float W = uRes.x * k;
    float t = uTime;

    vec2 sky = (p - vec2(0.58 * W, -0.18 * 1080.0)) / vec2(1400.0, 600.0);
    float sd = length(sky);
    vec3 col = mix(vec3(0.055, 0.086, 0.212), vec3(0.027, 0.043, 0.114), smoothstep(0.0, 0.45, sd));
    col = mix(col, vec3(0.008, 0.012, 0.031), smoothstep(0.45, 0.82, sd));

    vec2 sg = p / 44.0;
    vec2 si = floor(sg);
    float sh = hash12(si + 3.7);
    float top = 1.0 - smoothstep(60.0, 330.0, p.y);
    if (sh < 0.075 * top) {
        vec2 sr = hash22(si * 1.9 + 1.3);
        vec2 sc = (si + 0.2 + 0.6 * sr) * 44.0;
        float sdist = length(p - sc);
        float tw = 0.45 + 0.55 * (0.5 + 0.5 * sin(t * (0.45 + 0.4 * sr.x) + sh * 50.0));
        col += vec3(0.92, 0.94, 1.0) * exp(-sdist * sdist / 1.1) * (0.3 + 0.25 * sr.y) * tw * top;
    }

    vec3 light = vec3(0.0);
    float dust = 0.0;
    float on = 0.0;
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float x = i == 0 ? 0.12 : (i == 1 ? 0.37 : (i == 2 ? 0.63 : 0.88));
        float deg = i == 0 ? -20.0 : (i == 1 ? -7.0 : (i == 2 ? 7.0 : 20.0));
        float strength = i == 1 || i == 2 ? 0.13 : 0.16;
        float delay = i == 0 ? 0.0 : (i == 1 ? 0.12 : (i == 2 ? 0.05 : 0.18));
        float ang = radians(deg);

        float breathe = 0.85 - 0.15 * cos(3.14159 * (t + fi * 2.3) / 6.0);
        float lit = ignite(uIgnite - delay);
        on = max(on, lit);
        vec2 pivot = vec2(x * W, -80.0);
        vec4 b = beam(p, pivot, ang, strength, fi + 1.0, t);
        light += b.rgb * breathe * lit;
        dust += b.a * lit;

        vec2 dir = vec2(-sin(ang), cos(ang));
        light += lamp(p, pivot + dir * (80.0 / cos(ang))) * (0.75 + 0.25 * breathe) * lit;
    }
    col += light;
    col += vec3(0.95, 0.97, 1.0) * dust * 0.55;

    float band = 930.0;
    if (p.y > band) {
        float f = (p.y - band) / 150.0;
        vec3 dark = vec3(0.016, 0.024, 0.055);
        col = mix(col, dark, smoothstep(0.0, 0.35, f) * 0.9 + smoothstep(0.35, 1.0, f) * 0.1);
        float row = fract((p.y - band) / 18.0);
        col += vec3(1.0) * 0.025 * (1.0 - smoothstep(0.0, 1.2 / 18.0, row));
    }
    float roof = exp(-(p.y - band) * (p.y - band) / 0.7);
    float mid = 1.0 - abs(p.x / W - 0.5) * 2.0;
    col += vec3(1.0) * 0.25 * roof * mid;

    if (p.y > band - 40.0) {
        vec2 cell = vec2(96.0, 46.0);
        vec2 fg = (p - vec2(0.0, 944.0)) / cell;
        vec2 fi0 = floor(fg);
        for (int j = 0; j < 9; j++) {
            vec2 ci = fi0 + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
            float fh = hash12(ci + 71.3);
            if (ci.y >= 0.0 && ci.y <= 2.0 && fh < 0.34) {
                vec2 fr = hash22(ci * 2.31 + 9.1);
                vec2 fc0 = vec2((ci.x + 0.25 + 0.5 * fr.x) * cell.x, 944.0 + (ci.y + 0.3 + 0.4 * fr.y) * cell.y);
                float period = 7.0 + 4.0 * fract(fh * 31.7);
                float phase = fract(fh * 57.3 + fr.y) * period;
                float bright = flashCurve(fract((t + phase) / period)) * on;
                if (bright > 0.0) {
                    float fd = length(p - fc0);
                    float rad = 2.0 + 1.0 * fr.y;
                    float core = 1.0 - smoothstep(rad - 0.6, rad + 0.8, fd);
                    float glow = exp(-fd * fd / (7.0 * 7.0)) * 0.55;
                    float halo = exp(-fd * fd / (24.0 * 24.0)) * 0.22;
                    col += (vec3(1.0) * (core + glow) + vec3(0.78, 0.86, 1.0) * halo) * bright;
                }
            }
        }
    }

    col += (hash12(fc + 0.37) - 0.5) / 255.0;
    col = mix(vec3(0.008, 0.012, 0.031), col, clamp(uAmount, 0.0, 1.0));
    return vec4(clamp(col, 0.0, 1.0), 1.0);
}

half4 main(float2 fragCoord) {
    return half4(mainImage(fragCoord));
}
"""

    /** stadion.agsl för OpenGL ES (Shield). */
    val STADION_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;
uniform float uTime;

uniform float uIgnite;

uniform float uAmount;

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

float ignite(float t) {
    if (t <= 0.0) return 0.0;
    if (t < 0.30) return mix(0.0, 0.85, t / 0.30);
    if (t < 0.50) return mix(0.85, 0.12, (t - 0.30) / 0.20);
    if (t < 0.80) return mix(0.12, 1.0, (t - 0.50) / 0.30);
    if (t < 1.00) return mix(1.0, 0.40, (t - 0.80) / 0.20);
    if (t < 1.30) return mix(0.40, 1.0, (t - 1.00) / 0.30);
    return 1.0;
}

float flashCurve(float f) {
    if (f < 0.94) return 0.0;
    if (f < 0.95) return (f - 0.94) / 0.01;
    if (f < 0.965) return mix(1.0, 0.25, (f - 0.95) / 0.015);
    if (f < 0.98) return mix(0.25, 0.85, (f - 0.965) / 0.015);
    return mix(0.85, 0.0, (f - 0.98) / 0.02);
}

vec4 beam(vec2 p, vec2 pivot, float ang, float strength, float seed, float t) {
    vec2 dir = vec2(-sin(ang), cos(ang));
    vec2 nrm = vec2(cos(ang), sin(ang));
    vec2 d = p - pivot;
    float s = dot(d, dir);
    float u = dot(d, nrm);

    float hw = 78.0 + 0.075 * max(s, 0.0);
    float edge = 1.0 - smoothstep(hw - 46.0, hw + 46.0, abs(u));
    float core = exp(-u * u / (hw * hw * 0.28));
    float across = edge * (0.62 + 0.38 * core);

    float along = clamp(1.0 - s / 1100.0, 0.0, 1.0);
    along = along * along * (3.0 - 2.0 * along) * smoothstep(-20.0, 90.0, s);
    float light = across * along * strength;

    float dust = 0.0;
    float cs = 58.0;
    float v = 14.0 + 4.0 * seed;
    vec2 g = vec2(u, s + t * v) / cs;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h < 0.42) {
        vec2 r = hash22(gi * 1.37 + seed * 5.0);
        float sway = 6.0 * sin(t * (0.3 + 0.25 * r.y) + r.x * 6.2832);
        vec2 c = vec2((gi.x + 0.18 + 0.64 * r.x) * cs + sway, (gi.y + 0.18 + 0.64 * r.y) * cs - t * v);
        vec2 dd = vec2(u, s) - c;
        float rad = 0.9 + 1.5 * fract(h * 13.7);
        float dot1 = exp(-dot(dd, dd) / (rad * rad));
        float tw = 0.55 + 0.45 * sin(t * (0.8 + 0.9 * r.x) + h * 40.0);

        float mask = smoothstep(0.0, 160.0, s) * (1.0 - smoothstep(560.0, 980.0, s));
        dust = dot1 * (0.35 + 0.3 * fract(h * 7.1)) * tw * mask * edge;
    }
    return vec4(vec3(0.88, 0.92, 1.0) * light, dust);
}

vec3 lamp(vec2 p, vec2 c) {
    vec2 d = (p - c) / vec2(1.0, 0.72);
    float r2 = dot(d, d);
    float core = exp(-r2 / (16.0 * 16.0));
    float halo = exp(-r2 / (58.0 * 58.0));
    return vec3(1.0) * core * 0.55 + vec3(0.78, 0.86, 1.0) * halo * 0.22;
}

vec4 mainImage(vec2 fc) {
    float k = 1080.0 / uRes.y;
    vec2 p = fc * k;
    float W = uRes.x * k;
    float t = uTime;

    vec2 sky = (p - vec2(0.58 * W, -0.18 * 1080.0)) / vec2(1400.0, 600.0);
    float sd = length(sky);
    vec3 col = mix(vec3(0.055, 0.086, 0.212), vec3(0.027, 0.043, 0.114), smoothstep(0.0, 0.45, sd));
    col = mix(col, vec3(0.008, 0.012, 0.031), smoothstep(0.45, 0.82, sd));

    vec2 sg = p / 44.0;
    vec2 si = floor(sg);
    float sh = hash12(si + 3.7);
    float top = 1.0 - smoothstep(60.0, 330.0, p.y);
    if (sh < 0.075 * top) {
        vec2 sr = hash22(si * 1.9 + 1.3);
        vec2 sc = (si + 0.2 + 0.6 * sr) * 44.0;
        float sdist = length(p - sc);
        float tw = 0.45 + 0.55 * (0.5 + 0.5 * sin(t * (0.45 + 0.4 * sr.x) + sh * 50.0));
        col += vec3(0.92, 0.94, 1.0) * exp(-sdist * sdist / 1.1) * (0.3 + 0.25 * sr.y) * tw * top;
    }

    vec3 light = vec3(0.0);
    float dust = 0.0;
    float on = 0.0;
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float x = i == 0 ? 0.12 : (i == 1 ? 0.37 : (i == 2 ? 0.63 : 0.88));
        float deg = i == 0 ? -20.0 : (i == 1 ? -7.0 : (i == 2 ? 7.0 : 20.0));
        float strength = i == 1 || i == 2 ? 0.13 : 0.16;
        float delay = i == 0 ? 0.0 : (i == 1 ? 0.12 : (i == 2 ? 0.05 : 0.18));
        float ang = radians(deg);

        float breathe = 0.85 - 0.15 * cos(3.14159 * (t + fi * 2.3) / 6.0);
        float lit = ignite(uIgnite - delay);
        on = max(on, lit);
        vec2 pivot = vec2(x * W, -80.0);
        vec4 b = beam(p, pivot, ang, strength, fi + 1.0, t);
        light += b.rgb * breathe * lit;
        dust += b.a * lit;

        vec2 dir = vec2(-sin(ang), cos(ang));
        light += lamp(p, pivot + dir * (80.0 / cos(ang))) * (0.75 + 0.25 * breathe) * lit;
    }
    col += light;
    col += vec3(0.95, 0.97, 1.0) * dust * 0.55;

    float band = 930.0;
    if (p.y > band) {
        float f = (p.y - band) / 150.0;
        vec3 dark = vec3(0.016, 0.024, 0.055);
        col = mix(col, dark, smoothstep(0.0, 0.35, f) * 0.9 + smoothstep(0.35, 1.0, f) * 0.1);
        float row = fract((p.y - band) / 18.0);
        col += vec3(1.0) * 0.025 * (1.0 - smoothstep(0.0, 1.2 / 18.0, row));
    }
    float roof = exp(-(p.y - band) * (p.y - band) / 0.7);
    float mid = 1.0 - abs(p.x / W - 0.5) * 2.0;
    col += vec3(1.0) * 0.25 * roof * mid;

    if (p.y > band - 40.0) {
        vec2 cell = vec2(96.0, 46.0);
        vec2 fg = (p - vec2(0.0, 944.0)) / cell;
        vec2 fi0 = floor(fg);
        for (int j = 0; j < 9; j++) {
            vec2 ci = fi0 + vec2(float(j - (j / 3) * 3) - 1.0, float(j / 3) - 1.0);
            float fh = hash12(ci + 71.3);
            if (ci.y >= 0.0 && ci.y <= 2.0 && fh < 0.34) {
                vec2 fr = hash22(ci * 2.31 + 9.1);
                vec2 fc0 = vec2((ci.x + 0.25 + 0.5 * fr.x) * cell.x, 944.0 + (ci.y + 0.3 + 0.4 * fr.y) * cell.y);
                float period = 7.0 + 4.0 * fract(fh * 31.7);
                float phase = fract(fh * 57.3 + fr.y) * period;
                float bright = flashCurve(fract((t + phase) / period)) * on;
                if (bright > 0.0) {
                    float fd = length(p - fc0);
                    float rad = 2.0 + 1.0 * fr.y;
                    float core = 1.0 - smoothstep(rad - 0.6, rad + 0.8, fd);
                    float glow = exp(-fd * fd / (7.0 * 7.0)) * 0.55;
                    float halo = exp(-fd * fd / (24.0 * 24.0)) * 0.22;
                    col += (vec3(1.0) * (core + glow) + vec3(0.78, 0.86, 1.0) * halo) * bright;
                }
            }
        }
    }

    col += (hash12(fc + 0.37) - 0.5) / 255.0;
    col = mix(vec3(0.008, 0.012, 0.031), col, clamp(uAmount, 0.0, 1.0));
    return vec4(clamp(col, 0.0, 1.0), 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** rida.agsl för Skia (Windows). */
    val RIDA_SKSL: String = """
uniform float2 uRes;

uniform float4 uFrame;

uniform float uOpen;

uniform float uLag;

uniform float uStack;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash11(i), hash11(i + 1.0), u);
}

float vnoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float softplus(float z, float k) {
    float s = z / k;
    if (s > 12.0) return z;
    if (s < -12.0) return k * exp(s);
    return k * log(1.0 + exp(s));
}

float sigmoid(float z, float k) {
    return 1.0 / (1.0 + exp(-clamp(z / k, -30.0, 30.0)));
}

const float FLARE = 0.3;

vec4 cloth(float x, float y, float ec, float s, float e, float lag, float n, float seed, float px) {
    float spread = ec / n;

    float xb = ec * (e - s) / max(ec - s, 1e-4);
    float tau = 0.32 * spread * smoothstep(0.0, 0.03, ec - e) + 0.002;
    float yy = clamp(y, 0.0, 1.2);
    float lagB = lag * pow(yy, 1.25);
    float flare = FLARE * pow(yy, 1.6);
    float wide = 0.5 * spread;

    float X = x;
    for (int i = 0; i < 3; i++) {
        X = x - lagB * sigmoid(X - xb + 0.6 * spread, wide) - flare * softplus(X - xb, tau);
    }
    float gathered = sigmoid(X - xb, tau);
    float u = X / ec + (1.0 / s - 1.0 / ec) * softplus(X - xb, tau);
    float m = sigmoid(X - xb + 0.6 * spread, wide);
    float dxdX = 1.0 + lagB * m * (1.0 - m) / wide + flare * gathered;
    float dudX = 1.0 / ec + (1.0 / s - 1.0 / ec) * gathered;
    float dxdu = dxdX / dudX;

    float w = dxdu / n;
    float arc = 1.4 * spread;
    float depth = 0.5 * sqrt(max(arc * arc - w * w, 0.0));

    depth = min(depth, 0.65 * w);
    float f0 = n * u;
    depth *= 0.72 + 0.56 * vnoise(f0 * 0.6 + seed * 13.0);

    depth *= 0.8 + 0.2 * smoothstep(0.0, 0.3, yy);

    float irregular = 0.1 * sin(6.2831853 * (f0 * 0.29 + seed)) + 0.06 * sin(6.2831853 * (f0 * 0.63 + seed * 1.7));
    float wander = 0.08 * sin(6.2831853 * (yy * 0.62 + f0 * 0.23 + seed * 0.37)) + 0.035 * sin(6.2831853 * (yy * 1.5 + f0 * 0.41 + seed * 0.71));
    float f = f0 + irregular + wander;

    float pressed = clamp(1.0 - w / spread, 0.0, 1.0);
    float prof = pow(max(0.5 + 0.5 * cos(6.2831853 * f), 0.0), mix(1.1, 0.75, pressed));

    float sharp = smoothstep(1.8, 4.5, w / px);
    prof = mix(0.55, prof, sharp);

    float split = smoothstep(0.45, 1.0, yy) * 0.18 * (0.5 + 0.5 * cos(12.566371 * f + 1.3 + seed));
    float uneven = 0.06 * (vnoise2(vec2(f * 2.3 + seed * 5.0, yy * 5.0)) - 0.5);
    float h = depth * (prof + (split + uneven) * sharp);
    return vec4(h, depth, u, dxdu);
}

vec2 velvet(vec3 nrm, vec3 pos, vec3 lpos) {
    vec3 l = normalize(lpos - pos);
    float ndl = dot(nrm, l);

    float diffuse = clamp((ndl + 0.18) / 1.18, 0.0, 1.0);
    vec3 hv = normalize(l + vec3(0.0, 0.0, 1.0));
    float nh = clamp(dot(nrm, hv), 0.0, 1.0);
    float sin2 = 1.0 - nh * nh;

    float sheen = sin2 * sin2 * clamp(ndl + 0.2, 0.0, 1.0);
    return vec2(diffuse, sheen);
}

vec4 drape(vec2 fc, float side, float seed) {
    vec4 frame = uFrame.w > 0.0 ? uFrame : vec4(0.0, 0.0, uRes.x, uRes.y);
    float H = frame.w;
    float W = frame.z;
    vec2 q = (fc + frame.xy) / H;
    float aspect = W / H;

    float x = side < 0.5 ? q.x : aspect - q.x;
    float y = q.y;
    float px = 1.0 / H;
    float ec = aspect * 0.5 + 0.006;
    float s = max(uStack / H, 0.01) / (1.0 + FLARE);
    float e = mix(ec, s, clamp(uOpen, 0.0, 1.0));
    float lag = uLag * (ec - s);
    float n = 9.0;

    vec4 c0 = cloth(x, y, ec, s, e, lag, n, seed, px);

    float beyond = (c0.z - 1.0) * c0.w;
    if (beyond > 0.1) return vec4(0.0);
    float cover = 1.0 - smoothstep(-0.8 * px, 0.8 * px, beyond);
    float shadow = (0.5 * exp(-max(beyond, 0.0) / 0.012) + 0.2 * exp(-max(beyond, 0.0) / 0.032)) * (1.0 - cover);
    if (cover <= 0.0) return vec4(0.0, 0.0, 0.0, shadow);

    float h = c0.x;
    float depth = max(c0.y, 1e-4);
    float eps = 0.9 * px;

    float dhx = (cloth(x + eps, y, ec, s, e, lag, n, seed, px).x - h) / eps;
    float dhy = (cloth(x, y + eps, ec, s, e, lag, n, seed, px).x - h) / eps;
    if (side > 0.5) dhx = -dhx;
    vec3 nrm = normalize(vec3(-dhx, -dhy, 1.0));

    float sx = side < 0.5 ? x : aspect - x;
    vec3 pos = vec3(sx, y, h);
    vec3 keyPos = vec3(aspect * 0.5, -0.5, 1.6);
    vec3 sideNear = vec3(aspect * 0.5 + (side < 0.5 ? 1.0 : -1.0) * aspect * 0.62, 0.15, 0.75);
    vec3 sideFar = vec3(aspect * 0.5 - (side < 0.5 ? 1.0 : -1.0) * aspect * 0.62, 0.15, 0.75);
    vec3 footPos = vec3(sx, 1.12, 0.45);
    vec2 vk = velvet(nrm, pos, keyPos);
    vec2 vc = velvet(nrm, pos, sideNear);
    vec2 vo = velvet(nrm, pos, sideFar);
    vec2 vf = velvet(nrm, pos, footPos);
    float ndv = clamp(nrm.z, 0.0, 1.0);

    float d = 0.5 * c0.w / n;
    float riseIn = cloth(x + d, y, ec, s, e, lag, n, seed, px).x - h - d * 0.55;
    float riseOut = cloth(x - d, y, ec, s, e, lag, n, seed, px).x - h - d * 0.55;
    float litIn = 1.0 - smoothstep(0.0, 0.3 * depth, riseIn) * 0.85;
    float litOut = 1.0 - smoothstep(0.0, 0.3 * depth, riseOut) * 0.85;
    float litKey = 0.55 + 0.45 * min(litIn, litOut);

    float ao = mix(0.03, 1.0, pow(clamp(h / depth, 0.0, 1.0), 1.2));

    float poolX = (sx - aspect * 0.5) / (aspect * 0.38);
    float poolY = (y - 0.6) / 0.42;
    float pool = exp(-poolX * poolX - poolY * poolY);
    float key = 0.75 * (0.03 + 0.97 * pool);
    float foot = 0.6 * exp(-(1.0 - y) * 3.6);
    float near = 0.16 / (1.0 + 0.9 * dot(sideNear - pos, sideNear - pos));
    float far = 0.07 / (1.0 + 0.9 * dot(sideFar - pos, sideFar - pos));

    float vertical = 0.05 + 0.95 * smoothstep(0.0, 0.3, y);

    vec3 body = vec3(0.18, 0.005, 0.008);
    vec3 sheenCol = vec3(0.95, 0.21, 0.1);
    float pile = 0.6 * vnoise2(vec2(c0.z * 34.0, y * 9.0) + seed * 7.0) + 0.4 * vnoise2(vec2(c0.z * 125.0, y * 30.0) + seed * 3.0);
    float diffuse = vk.x * key * litKey + vc.x * near * litIn + vo.x * far * litOut + vf.x * foot;
    float sheen = vk.y * key * litKey + vc.y * near * litIn + vo.y * far * litOut + vf.y * foot;
    float rim = pow(1.0 - ndv, 3.0) * (0.4 * key + near);
    vec3 col = body * (0.8 * diffuse + 0.015) * ao * (0.9 + 0.2 * pile);
    col += sheenCol * (0.5 * sheen + 0.12 * rim) * ao * (0.7 + 0.6 * pile) * 0.6;
    col *= vertical;

    col *= 0.5 + 0.5 * smoothstep(0.0, 0.007, -beyond);

    col *= 0.97 + 0.06 * hash12(fc + seed * 31.0);

    col = vec3(1.0) - exp(-col * 2.3);
    col = pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2));
    return vec4(col * cover, cover);
}

vec4 mainImage(vec2 fc) {
    vec4 left = drape(fc, 0.0, 0.31);
    vec4 right = drape(fc, 1.0, 0.77);

    return right + left * (1.0 - right.a);
}

half4 main(float2 fragCoord) {
    return half4(mainImage(fragCoord));
}
"""

    /** rida.agsl för OpenGL ES (Shield). */
    val RIDA_GLSL: String = """
#version 300 es
precision highp float;
precision highp int;

uniform vec2 uRes;

uniform vec4 uFrame;

uniform float uOpen;

uniform float uLag;

uniform float uStack;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash11(i), hash11(i + 1.0), u);
}

float vnoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float softplus(float z, float k) {
    float s = z / k;
    if (s > 12.0) return z;
    if (s < -12.0) return k * exp(s);
    return k * log(1.0 + exp(s));
}

float sigmoid(float z, float k) {
    return 1.0 / (1.0 + exp(-clamp(z / k, -30.0, 30.0)));
}

const float FLARE = 0.3;

vec4 cloth(float x, float y, float ec, float s, float e, float lag, float n, float seed, float px) {
    float spread = ec / n;

    float xb = ec * (e - s) / max(ec - s, 1e-4);
    float tau = 0.32 * spread * smoothstep(0.0, 0.03, ec - e) + 0.002;
    float yy = clamp(y, 0.0, 1.2);
    float lagB = lag * pow(yy, 1.25);
    float flare = FLARE * pow(yy, 1.6);
    float wide = 0.5 * spread;

    float X = x;
    for (int i = 0; i < 3; i++) {
        X = x - lagB * sigmoid(X - xb + 0.6 * spread, wide) - flare * softplus(X - xb, tau);
    }
    float gathered = sigmoid(X - xb, tau);
    float u = X / ec + (1.0 / s - 1.0 / ec) * softplus(X - xb, tau);
    float m = sigmoid(X - xb + 0.6 * spread, wide);
    float dxdX = 1.0 + lagB * m * (1.0 - m) / wide + flare * gathered;
    float dudX = 1.0 / ec + (1.0 / s - 1.0 / ec) * gathered;
    float dxdu = dxdX / dudX;

    float w = dxdu / n;
    float arc = 1.4 * spread;
    float depth = 0.5 * sqrt(max(arc * arc - w * w, 0.0));

    depth = min(depth, 0.65 * w);
    float f0 = n * u;
    depth *= 0.72 + 0.56 * vnoise(f0 * 0.6 + seed * 13.0);

    depth *= 0.8 + 0.2 * smoothstep(0.0, 0.3, yy);

    float irregular = 0.1 * sin(6.2831853 * (f0 * 0.29 + seed)) + 0.06 * sin(6.2831853 * (f0 * 0.63 + seed * 1.7));
    float wander = 0.08 * sin(6.2831853 * (yy * 0.62 + f0 * 0.23 + seed * 0.37)) + 0.035 * sin(6.2831853 * (yy * 1.5 + f0 * 0.41 + seed * 0.71));
    float f = f0 + irregular + wander;

    float pressed = clamp(1.0 - w / spread, 0.0, 1.0);
    float prof = pow(max(0.5 + 0.5 * cos(6.2831853 * f), 0.0), mix(1.1, 0.75, pressed));

    float sharp = smoothstep(1.8, 4.5, w / px);
    prof = mix(0.55, prof, sharp);

    float split = smoothstep(0.45, 1.0, yy) * 0.18 * (0.5 + 0.5 * cos(12.566371 * f + 1.3 + seed));
    float uneven = 0.06 * (vnoise2(vec2(f * 2.3 + seed * 5.0, yy * 5.0)) - 0.5);
    float h = depth * (prof + (split + uneven) * sharp);
    return vec4(h, depth, u, dxdu);
}

vec2 velvet(vec3 nrm, vec3 pos, vec3 lpos) {
    vec3 l = normalize(lpos - pos);
    float ndl = dot(nrm, l);

    float diffuse = clamp((ndl + 0.18) / 1.18, 0.0, 1.0);
    vec3 hv = normalize(l + vec3(0.0, 0.0, 1.0));
    float nh = clamp(dot(nrm, hv), 0.0, 1.0);
    float sin2 = 1.0 - nh * nh;

    float sheen = sin2 * sin2 * clamp(ndl + 0.2, 0.0, 1.0);
    return vec2(diffuse, sheen);
}

vec4 drape(vec2 fc, float side, float seed) {
    vec4 frame = uFrame.w > 0.0 ? uFrame : vec4(0.0, 0.0, uRes.x, uRes.y);
    float H = frame.w;
    float W = frame.z;
    vec2 q = (fc + frame.xy) / H;
    float aspect = W / H;

    float x = side < 0.5 ? q.x : aspect - q.x;
    float y = q.y;
    float px = 1.0 / H;
    float ec = aspect * 0.5 + 0.006;
    float s = max(uStack / H, 0.01) / (1.0 + FLARE);
    float e = mix(ec, s, clamp(uOpen, 0.0, 1.0));
    float lag = uLag * (ec - s);
    float n = 9.0;

    vec4 c0 = cloth(x, y, ec, s, e, lag, n, seed, px);

    float beyond = (c0.z - 1.0) * c0.w;
    if (beyond > 0.1) return vec4(0.0);
    float cover = 1.0 - smoothstep(-0.8 * px, 0.8 * px, beyond);
    float shadow = (0.5 * exp(-max(beyond, 0.0) / 0.012) + 0.2 * exp(-max(beyond, 0.0) / 0.032)) * (1.0 - cover);
    if (cover <= 0.0) return vec4(0.0, 0.0, 0.0, shadow);

    float h = c0.x;
    float depth = max(c0.y, 1e-4);
    float eps = 0.9 * px;

    float dhx = (cloth(x + eps, y, ec, s, e, lag, n, seed, px).x - h) / eps;
    float dhy = (cloth(x, y + eps, ec, s, e, lag, n, seed, px).x - h) / eps;
    if (side > 0.5) dhx = -dhx;
    vec3 nrm = normalize(vec3(-dhx, -dhy, 1.0));

    float sx = side < 0.5 ? x : aspect - x;
    vec3 pos = vec3(sx, y, h);
    vec3 keyPos = vec3(aspect * 0.5, -0.5, 1.6);
    vec3 sideNear = vec3(aspect * 0.5 + (side < 0.5 ? 1.0 : -1.0) * aspect * 0.62, 0.15, 0.75);
    vec3 sideFar = vec3(aspect * 0.5 - (side < 0.5 ? 1.0 : -1.0) * aspect * 0.62, 0.15, 0.75);
    vec3 footPos = vec3(sx, 1.12, 0.45);
    vec2 vk = velvet(nrm, pos, keyPos);
    vec2 vc = velvet(nrm, pos, sideNear);
    vec2 vo = velvet(nrm, pos, sideFar);
    vec2 vf = velvet(nrm, pos, footPos);
    float ndv = clamp(nrm.z, 0.0, 1.0);

    float d = 0.5 * c0.w / n;
    float riseIn = cloth(x + d, y, ec, s, e, lag, n, seed, px).x - h - d * 0.55;
    float riseOut = cloth(x - d, y, ec, s, e, lag, n, seed, px).x - h - d * 0.55;
    float litIn = 1.0 - smoothstep(0.0, 0.3 * depth, riseIn) * 0.85;
    float litOut = 1.0 - smoothstep(0.0, 0.3 * depth, riseOut) * 0.85;
    float litKey = 0.55 + 0.45 * min(litIn, litOut);

    float ao = mix(0.03, 1.0, pow(clamp(h / depth, 0.0, 1.0), 1.2));

    float poolX = (sx - aspect * 0.5) / (aspect * 0.38);
    float poolY = (y - 0.6) / 0.42;
    float pool = exp(-poolX * poolX - poolY * poolY);
    float key = 0.75 * (0.03 + 0.97 * pool);
    float foot = 0.6 * exp(-(1.0 - y) * 3.6);
    float near = 0.16 / (1.0 + 0.9 * dot(sideNear - pos, sideNear - pos));
    float far = 0.07 / (1.0 + 0.9 * dot(sideFar - pos, sideFar - pos));

    float vertical = 0.05 + 0.95 * smoothstep(0.0, 0.3, y);

    vec3 body = vec3(0.18, 0.005, 0.008);
    vec3 sheenCol = vec3(0.95, 0.21, 0.1);
    float pile = 0.6 * vnoise2(vec2(c0.z * 34.0, y * 9.0) + seed * 7.0) + 0.4 * vnoise2(vec2(c0.z * 125.0, y * 30.0) + seed * 3.0);
    float diffuse = vk.x * key * litKey + vc.x * near * litIn + vo.x * far * litOut + vf.x * foot;
    float sheen = vk.y * key * litKey + vc.y * near * litIn + vo.y * far * litOut + vf.y * foot;
    float rim = pow(1.0 - ndv, 3.0) * (0.4 * key + near);
    vec3 col = body * (0.8 * diffuse + 0.015) * ao * (0.9 + 0.2 * pile);
    col += sheenCol * (0.5 * sheen + 0.12 * rim) * ao * (0.7 + 0.6 * pile) * 0.6;
    col *= vertical;

    col *= 0.5 + 0.5 * smoothstep(0.0, 0.007, -beyond);

    col *= 0.97 + 0.06 * hash12(fc + seed * 31.0);

    col = vec3(1.0) - exp(-col * 2.3);
    col = pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2));
    return vec4(col * cover, cover);
}

vec4 mainImage(vec2 fc) {
    vec4 left = drape(fc, 0.0, 0.31);
    vec4 right = drape(fc, 1.0, 0.77);

    return right + left * (1.0 - right.a);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""

    /** syra.agsl för Skia (Windows). */
    val SYRA_SKSL: String = """
uniform float2 uRes;
uniform float uTime;
uniform vec3 uBg;
uniform vec3 uC1;
uniform vec3 uC2;
uniform vec3 uC3;
uniform vec3 uC4;
uniform float uDim;
uniform float4 uView;

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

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

vec2 beam(vec2 p, vec2 pivot, float ang, float strength, float seed, float t) {
    vec2 dir = vec2(-sin(ang), cos(ang));
    vec2 nrm = vec2(cos(ang), sin(ang));
    vec2 d = p - pivot;
    float s = dot(d, dir);
    float u = dot(d, nrm);

    float hw = 70.0 + 0.11 * max(s, 0.0);
    float edge = 1.0 - smoothstep(hw - 52.0, hw + 52.0, abs(u));
    float core = exp(-u * u / (hw * hw * 0.25));
    float across = edge * (0.55 + 0.45 * core);

    float along = clamp(1.0 - s / 1150.0, 0.0, 1.0);
    along = along * along * (3.0 - 2.0 * along) * smoothstep(-20.0, 110.0, s);
    float light = across * along * strength;

    float dust = 0.0;
    float cs = 54.0;
    float v = 9.0 + 3.0 * seed;
    vec2 g = vec2(u, s + t * v) / cs;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h < 0.46) {
        vec2 r = hash22(gi * 1.37 + seed * 5.0);
        float sway = 5.0 * sin(t * (0.22 + 0.18 * r.y) + r.x * 6.2832);
        vec2 c = vec2((gi.x + 0.2 + 0.6 * r.x) * cs + sway, (gi.y + 0.2 + 0.6 * r.y) * cs - t * v);
        vec2 dd = vec2(u, s) - c;
        float rad = 0.9 + 1.6 * fract(h * 13.7);
        float dot1 = exp(-dot(dd, dd) / (rad * rad));
        float tw = 0.55 + 0.45 * sin(t * (0.5 + 0.6 * r.x) + h * 40.0);

        float mask = smoothstep(0.0, 150.0, s) * (1.0 - smoothstep(620.0, 1050.0, s));
        dust = dot1 * (0.35 + 0.35 * fract(h * 7.1)) * tw * mask * edge;
    }
    return vec2(light, dust);
}

float motes(vec2 p, float cell, float speed, float seed, float t, float chance, float size) {
    vec2 g = vec2(p.x, p.y + t * speed) / cell;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h > chance) return 0.0;
    vec2 r = hash22(gi * 1.37 + seed * 5.0);
    float sway = 0.07 * cell * sin(t * (0.16 + 0.14 * r.y) + r.x * 6.2832);
    vec2 c = vec2((gi.x + 0.22 + 0.56 * r.x) * cell + sway, (gi.y + 0.22 + 0.56 * r.y) * cell - t * speed);
    vec2 d = p - c;
    float rad = size * (0.6 + 0.8 * fract(h * 13.7));
    float core = exp(-dot(d, d) / (rad * rad));
    float tw = 0.5 + 0.5 * sin(t * (0.35 + 0.45 * r.x) + h * 40.0);
    return core * (0.35 + 0.65 * fract(h * 7.1)) * (0.3 + 0.7 * tw);
}

vec4 mainImage(vec2 fc) {
    float k = 1080.0 / uRes.y;
    vec2 p = fc * k;
    float W = uRes.x * k;
    float t = uTime;

    p += vec2(uView.y, -(uView.z + 0.06)) * 0.12 * 1080.0;

    vec3 lime = lin(uC1);
    vec3 pale = lin(uC3);
    vec3 deep = lin(uC4);
    vec3 col = lin(uBg);

    vec2 hz = (p - vec2(0.5 * W, -120.0)) / vec2(1.1 * W, 620.0);
    col += deep * exp(-dot(hz, hz) * 3.0) * 0.5;

    float light = 0.0;
    float dust = 0.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float x = i == 0 ? 0.16 : (i == 1 ? 0.52 : 0.86);
        float deg = i == 0 ? -17.0 : (i == 1 ? 4.0 : 19.0);
        float strength = i == 1 ? 0.10 : 0.13;
        float breathe = 0.82 - 0.18 * cos(3.14159 * (t + fi * 3.1) / 9.0);
        vec2 b = beam(p, vec2(x * W, -90.0), radians(deg), strength, fi + 1.0, t);
        light += b.x * breathe;
        dust += b.y;
    }
    vec3 tint = mix(lime, pale, 0.2);
    col += tint * light * 0.62 + deep * light * 1.1;
    col += mix(lime, pale, 0.65) * dust * 0.55;

    col += mix(lime, pale, 0.5) * motes(p, 46.0, 5.0, 7.0, t, 0.22, 1.0) * 0.035;

    vec2 v = (p - vec2(0.5 * W, 520.0)) / vec2(0.62 * W, 640.0);
    col *= 1.0 - 0.4 * smoothstep(0.55, 1.25, length(v));

    col *= 1.0 - 0.6 * uDim;
    col = (col * (2.51 * col + 0.03)) / (col * (2.43 * col + 0.59) + 0.14);
    col = pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2));

    col += (hash12(fc + fract(t) * 91.0) - 0.5) / 255.0;
    return vec4(col, 1.0);
}

half4 main(float2 fragCoord) {
    return half4(mainImage(fragCoord));
}
"""

    /** syra.agsl för OpenGL ES (Shield). */
    val SYRA_GLSL: String = """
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

vec3 lin(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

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

vec2 beam(vec2 p, vec2 pivot, float ang, float strength, float seed, float t) {
    vec2 dir = vec2(-sin(ang), cos(ang));
    vec2 nrm = vec2(cos(ang), sin(ang));
    vec2 d = p - pivot;
    float s = dot(d, dir);
    float u = dot(d, nrm);

    float hw = 70.0 + 0.11 * max(s, 0.0);
    float edge = 1.0 - smoothstep(hw - 52.0, hw + 52.0, abs(u));
    float core = exp(-u * u / (hw * hw * 0.25));
    float across = edge * (0.55 + 0.45 * core);

    float along = clamp(1.0 - s / 1150.0, 0.0, 1.0);
    along = along * along * (3.0 - 2.0 * along) * smoothstep(-20.0, 110.0, s);
    float light = across * along * strength;

    float dust = 0.0;
    float cs = 54.0;
    float v = 9.0 + 3.0 * seed;
    vec2 g = vec2(u, s + t * v) / cs;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h < 0.46) {
        vec2 r = hash22(gi * 1.37 + seed * 5.0);
        float sway = 5.0 * sin(t * (0.22 + 0.18 * r.y) + r.x * 6.2832);
        vec2 c = vec2((gi.x + 0.2 + 0.6 * r.x) * cs + sway, (gi.y + 0.2 + 0.6 * r.y) * cs - t * v);
        vec2 dd = vec2(u, s) - c;
        float rad = 0.9 + 1.6 * fract(h * 13.7);
        float dot1 = exp(-dot(dd, dd) / (rad * rad));
        float tw = 0.55 + 0.45 * sin(t * (0.5 + 0.6 * r.x) + h * 40.0);

        float mask = smoothstep(0.0, 150.0, s) * (1.0 - smoothstep(620.0, 1050.0, s));
        dust = dot1 * (0.35 + 0.35 * fract(h * 7.1)) * tw * mask * edge;
    }
    return vec2(light, dust);
}

float motes(vec2 p, float cell, float speed, float seed, float t, float chance, float size) {
    vec2 g = vec2(p.x, p.y + t * speed) / cell;
    vec2 gi = floor(g);
    float h = hash12(gi + seed * 17.0);
    if (h > chance) return 0.0;
    vec2 r = hash22(gi * 1.37 + seed * 5.0);
    float sway = 0.07 * cell * sin(t * (0.16 + 0.14 * r.y) + r.x * 6.2832);
    vec2 c = vec2((gi.x + 0.22 + 0.56 * r.x) * cell + sway, (gi.y + 0.22 + 0.56 * r.y) * cell - t * speed);
    vec2 d = p - c;
    float rad = size * (0.6 + 0.8 * fract(h * 13.7));
    float core = exp(-dot(d, d) / (rad * rad));
    float tw = 0.5 + 0.5 * sin(t * (0.35 + 0.45 * r.x) + h * 40.0);
    return core * (0.35 + 0.65 * fract(h * 7.1)) * (0.3 + 0.7 * tw);
}

vec4 mainImage(vec2 fc) {
    float k = 1080.0 / uRes.y;
    vec2 p = fc * k;
    float W = uRes.x * k;
    float t = uTime;

    p += vec2(uView.y, -(uView.z + 0.06)) * 0.12 * 1080.0;

    vec3 lime = lin(uC1);
    vec3 pale = lin(uC3);
    vec3 deep = lin(uC4);
    vec3 col = lin(uBg);

    vec2 hz = (p - vec2(0.5 * W, -120.0)) / vec2(1.1 * W, 620.0);
    col += deep * exp(-dot(hz, hz) * 3.0) * 0.5;

    float light = 0.0;
    float dust = 0.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float x = i == 0 ? 0.16 : (i == 1 ? 0.52 : 0.86);
        float deg = i == 0 ? -17.0 : (i == 1 ? 4.0 : 19.0);
        float strength = i == 1 ? 0.10 : 0.13;
        float breathe = 0.82 - 0.18 * cos(3.14159 * (t + fi * 3.1) / 9.0);
        vec2 b = beam(p, vec2(x * W, -90.0), radians(deg), strength, fi + 1.0, t);
        light += b.x * breathe;
        dust += b.y;
    }
    vec3 tint = mix(lime, pale, 0.2);
    col += tint * light * 0.62 + deep * light * 1.1;
    col += mix(lime, pale, 0.65) * dust * 0.55;

    col += mix(lime, pale, 0.5) * motes(p, 46.0, 5.0, 7.0, t, 0.22, 1.0) * 0.035;

    vec2 v = (p - vec2(0.5 * W, 520.0)) / vec2(0.62 * W, 640.0);
    col *= 1.0 - 0.4 * smoothstep(0.55, 1.25, length(v));

    col *= 1.0 - 0.6 * uDim;
    col = (col * (2.51 * col + 0.03)) / (col * (2.43 * col + 0.59) + 0.14);
    col = pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2));

    col += (hash12(fc + fract(t) * 91.0) - 0.5) / 255.0;
    return vec4(col, 1.0);
}

out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""
}
