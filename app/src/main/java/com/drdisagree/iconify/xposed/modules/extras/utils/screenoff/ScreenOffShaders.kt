/*
 * Copyright (C) 2012 The Android Open Source Project
 * Copyright (C) 2018 The Dirty Unicorns Project
 * Copyright (C) 2022 The Potato Open Sauce Project
 * Copyright (C) 2026 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.drdisagree.iconify.xposed.modules.extras.utils.screenoff

object ScreenOffShaders {

    const val TEX_VERTEX_SHADER = """
uniform mat4 u_proj;
uniform mat4 u_tex;
attribute vec2 a_pos;
attribute vec2 a_uv;
varying vec2 v_uv;
void main() {
    v_uv = (u_tex * vec4(a_uv, 0.0, 1.0)).xy;
    gl_Position = u_proj * vec4(a_pos, 0.0, 1.0);
}
"""

    const val TEX_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES u_texture;
uniform float u_brightness;
uniform float u_saturation;
uniform vec2 u_iris_center;
uniform float u_iris_radius;
uniform float u_iris_feather;
varying vec2 v_uv;
void main() {
    vec3 c = texture2D(u_texture, v_uv).rgb;
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(luma), c, u_saturation);
    float mask = 1.0;
    if (u_iris_radius >= 0.0) {
        float d = distance(gl_FragCoord.xy, u_iris_center);
        mask = 1.0 - smoothstep(u_iris_radius - u_iris_feather,
                u_iris_radius, d);
    }
    gl_FragColor = vec4(c * (u_brightness * mask), 1.0);
}
"""

    const val SOLID_VERTEX_SHADER = """
uniform mat4 u_proj;
attribute vec2 a_pos;
void main() {
    gl_Position = u_proj * vec4(a_pos, 0.0, 1.0);
}
"""

    const val SOLID_FRAGMENT_SHADER = """
precision mediump float;
uniform vec4 u_color;
void main() {
    gl_FragColor = u_color;
}
"""

    const val BLACKHOLE_VERTEX_SHADER = """
uniform mat4 u_proj;
attribute vec2 a_pos;
varying vec2 v_pos;
void main() {
    v_pos = a_pos;
    gl_Position = u_proj * vec4(a_pos, 0.0, 1.0);
}
"""

    const val BLACKHOLE_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES u_texture;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform vec2 u_anchor;
uniform float u_min_dim;
uniform float u_max_r;
uniform float u_collapse;
uniform float u_suction;
uniform float u_swirl;
uniform float u_chroma;
uniform float u_horizon;
uniform float u_glow;
uniform float u_feather;
uniform float u_brightness;
varying vec2 v_pos;
vec3 sampleWarped(vec2 qVec) {
    vec2 srcNorm = (u_anchor + qVec * u_min_dim) / u_res;
    vec2 edgeDist = min(srcNorm, 1.0 - srcNorm);
    float minEdge = min(edgeDist.x, edgeDist.y);
    float mask = (u_feather <= 0.0)
            ? step(0.0, minEdge)
            : smoothstep(0.0, u_feather, minEdge);
    vec2 clamped = clamp(srcNorm, 0.0, 1.0);
    vec2 uv = (u_screen_to_tex * vec4(clamped, 0.0, 1.0)).xy;
    return texture2D(u_texture, uv).rgb * mask;
}
void main() {
    if (u_brightness <= 0.0001) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 p = (v_pos - u_anchor) / u_min_dim;
    float dist = length(p);
    float rn = dist / u_max_r;
    float invScale = 1.0 / max(1.0 - u_collapse, 0.0001);
    float grav = 1.0 + 1.15 * u_suction * exp(-2.2 * rn);
    vec2 q = p * (invScale * grav);
    float neck = 1.0 + 0.75 * u_suction * exp(-2.0 * abs(p.x));
    q.y *= neck;
    float angle = u_swirl * exp(-1.6 * rn);
    float ca = cos(angle);
    float sa = sin(angle);
    q = vec2(q.x * ca - q.y * sa, q.x * sa + q.y * ca);
    vec3 c;
    if (u_chroma > 0.0001) {
        c.r = sampleWarped(q * (1.0 - u_chroma)).r;
        c.g = sampleWarped(q).g;
        c.b = sampleWarped(q * (1.0 + u_chroma)).b;
    } else {
        c = sampleWarped(q);
    }
    float horizon = (u_horizon <= 0.0) ? 1.0 : smoothstep(0.0, u_horizon, dist);
    c *= horizon * u_brightness;
    if (u_glow > 0.0001) {
        float rimDist = (dist - u_horizon * 1.35) / 0.04;
        float rim = exp(-rimDist * rimDist) * u_glow;
        c = min(c + vec3(rim), vec3(1.0));
    }
    gl_FragColor = vec4(c, 1.0);
}
"""

    private const val FRAGMENT_PRECISION = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
"""

    private const val NOISE_GLSL = """
float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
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
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + vec2(17.1, 9.7);
        a *= 0.5;
    }
    return v / 0.9375;
}
"""

    const val BURN_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
""" + FRAGMENT_PRECISION + """
uniform samplerExternalOES u_texture;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform vec2 u_anchor;
uniform float u_min_dim;
uniform float u_max_r;
uniform float u_front;
uniform float u_time;
uniform vec3 u_accent;
uniform float u_brightness;
varying vec2 v_pos;
""" + NOISE_GLSL + """
void main() {
    if (u_brightness <= 0.0001) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float d = length(v_pos - u_anchor) / (u_min_dim * u_max_r);
    if (u_front - d > 0.5) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 srcNorm = v_pos / u_res;
    if (u_front - d < -0.27) {
        vec2 uv = (u_screen_to_tex * vec4(srcNorm, 0.0, 1.0)).xy;
        gl_FragColor = vec4(texture2D(u_texture, uv).rgb * u_brightness, 1.0);
        return;
    }
    vec2 np = v_pos / u_min_dim;
    float n = fbm(np * 4.0);
    float fine = vnoise(np * 26.0);
    float s = d + (n - 0.5) * 0.24 + (fine - 0.5) * 0.05;
    float e = u_front - s;
    vec3 c;
    if (e < 0.0) {
        float heat = smoothstep(-0.12, 0.0, e);
        if (heat > 0.0) {
            vec2 warp = (vec2(vnoise(np * 18.0 + vec2(0.0, u_time * 3.0)),
                    vnoise(np * 18.0 + vec2(7.3, -u_time * 3.0))) - 0.5)
                    * (0.006 * heat);
            srcNorm = clamp(srcNorm + warp, 0.0, 1.0);
        }
        vec2 uv = (u_screen_to_tex * vec4(srcNorm, 0.0, 1.0)).xy;
        c = texture2D(u_texture, uv).rgb;
        c = mix(c, c * 0.55 + u_accent * 0.12, heat * 0.7);
        c *= 1.0 - 0.85 * smoothstep(-0.035, -0.004, e);
        c += u_accent * (exp(e / 0.006) * 0.9);
    } else {
        float rim = exp(-e / 0.010);
        float glow = exp(-e / 0.045) * 0.55;
        float flick = 0.65 + 0.7 * vnoise(np * 30.0 + vec2(0.0, u_time * 8.0));
        c = u_accent * ((rim * 1.3 + glow) * flick);
        c = mix(c, vec3(1.0, 0.96, 0.88),
                clamp(rim * flick - 0.6, 0.0, 1.0) * 0.8);
        vec2 cg = np * 60.0;
        vec2 cell = floor(cg);
        float h = hash12(cell);
        if (h > 0.965) {
            float spark = smoothstep(0.38, 0.08, length(fract(cg) - 0.5));
            float life = 1.0
                    - smoothstep(0.0, 0.12 + 0.2 * hash12(cell + 3.1), e);
            float tw = 0.6 + 0.4 * sin(u_time * 40.0 + h * 90.0);
            c += u_accent * (spark * life * tw * 1.6);
        }
    }
    gl_FragColor = vec4(min(c, vec3(1.0)) * u_brightness, 1.0);
}
"""

    private const val PARTICLE_RELEASE_GLSL = """
uniform vec2 u_anchor;
uniform vec2 u_tilt;
uniform float u_s_range;
uniform float u_grain;
uniform float u_min_dim;
uniform float u_t;
""" + NOISE_GLSL + """
float releaseTime(vec2 cell) {
    vec2 center = (cell + 0.5) * u_grain;
    vec2 dv = center - u_anchor;
    dv.y *= (dv.y > 0.0) ? u_tilt.x : u_tilt.y;
    float s = clamp(length(dv) / u_s_range, 0.0, 1.0);
    float ragged = vnoise(center / (u_min_dim * 0.07));
    return 0.01 + s * 0.62 + (hash12(cell) * 0.6 + ragged * 0.4) * 0.15;
}
"""

    const val PARTICLE_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
""" + FRAGMENT_PRECISION + """
uniform samplerExternalOES u_texture;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform float u_brightness;
varying vec2 v_pos;
""" + PARTICLE_RELEASE_GLSL + """
void main() {
    vec2 cell = floor(v_pos / u_grain);
    float rel = releaseTime(cell);
    if (u_brightness <= 0.0001 || u_t >= rel) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 uv = (u_screen_to_tex * vec4(v_pos / u_res, 0.0, 1.0)).xy;
    vec3 c = texture2D(u_texture, uv).rgb;
    float pre = smoothstep(rel - 0.07, rel, u_t) * smoothstep(0.0, 0.02, u_t);
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float spark = step(0.55, hash12(cell + 5.7));
    c = mix(c, vec3(luma) * 1.3 + 0.1 * spark, pre * 0.55);
    c *= 1.0 - pre * 0.6 * (1.0 - spark);
    gl_FragColor = vec4(min(c, vec3(1.0)) * u_brightness, 1.0);
}
"""

    const val GRAIN_VERTEX_SHADER = """
uniform mat4 u_proj;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform float u_life;
uniform vec2 u_wind;
uniform float u_drift;
attribute vec2 a_cell;
varying vec2 v_uv;
varying float v_alpha;
varying float v_lp;
""" + PARTICLE_RELEASE_GLSL + """
void main() {
    float lp = (u_t - releaseTime(a_cell)) / u_life;
    if (lp < 0.0 || lp >= 1.0) {
        v_uv = vec2(0.0);
        v_alpha = 0.0;
        v_lp = 0.0;
        gl_PointSize = 1.0;
        gl_Position = vec4(-2.0, -2.0, 0.0, 1.0);
        return;
    }
    vec2 center = (a_cell + 0.5) * u_grain;
    float r1 = hash12(a_cell + 19.19);
    float r2 = hash12(a_cell + 73.31);
    vec2 away = center - u_anchor;
    vec2 base = normalize(away / max(length(away), 1.0) + u_wind);
    float ang = (r1 - 0.5) * 1.1;
    float ca = cos(ang);
    float sa = sin(ang);
    vec2 dir = vec2(base.x * ca - base.y * sa, base.x * sa + base.y * ca);
    float travel = u_drift * (0.35 + 0.9 * r2) * lp * (0.3 + 0.7 * lp);
    float wobble = sin(lp * 9.0 + r1 * 6.2832) * u_grain * 1.5 * lp;
    vec2 pos = center + dir * travel + vec2(-dir.y, dir.x) * wobble;
    v_uv = (u_screen_to_tex * vec4(center / u_res, 0.0, 1.0)).xy;
    v_alpha = pow(1.0 - lp, 0.9);
    v_lp = lp;
    gl_PointSize = max(1.0, u_grain * mix(1.0, 0.5, lp));
    gl_Position = u_proj * vec4(pos, 0.0, 1.0);
}
"""

    const val GRAIN_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
""" + FRAGMENT_PRECISION + """
uniform samplerExternalOES u_texture;
uniform float u_brightness;
varying vec2 v_uv;
varying float v_alpha;
varying float v_lp;
void main() {
    vec3 c = texture2D(u_texture, v_uv).rgb;
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(c, vec3(luma) * 1.3 + 0.12, 0.4 + 0.4 * v_lp);
    float a = v_alpha * u_brightness;
    gl_FragColor = vec4(min(c, vec3(1.0)) * a, a);
}
"""

    private const val FX_HEADER = """
#extension GL_OES_EGL_image_external : require
""" + FRAGMENT_PRECISION + """
uniform samplerExternalOES u_texture;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform vec2 u_anchor;
uniform float u_min_dim;
uniform float u_max_r;
uniform float u_t;
uniform vec3 u_accent;
uniform vec2 u_corner;
uniform vec2 u_dir;
uniform float u_front;
uniform float u_radius;
varying vec2 v_pos;
""" + NOISE_GLSL + """
vec3 tex(vec2 pos) {
    vec2 n = clamp(pos / u_res, 0.0, 1.0);
    return texture2D(u_texture, (u_screen_to_tex * vec4(n, 0.0, 1.0)).xy).rgb;
}
float radialAt(vec2 pos) {
    return clamp(length(pos - u_anchor) / (u_min_dim * u_max_r), 0.0, 1.0);
}
float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}
"""

    const val NEON_FRAGMENT_SHADER = FX_HEADER + """
void main() {
    vec3 c = tex(v_pos);
    float lt = clamp((u_t - radialAt(v_pos) * 0.35) / 0.65, 0.0, 1.0);
    if (lt <= 0.0) {
        gl_FragColor = vec4(c, 1.0);
        return;
    }
    if (lt >= 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float k = max(1.5, u_min_dim / 540.0);
    float s00 = luma(tex(v_pos + vec2(-k, -k)));
    float s10 = luma(tex(v_pos + vec2(0.0, -k)));
    float s20 = luma(tex(v_pos + vec2(k, -k)));
    float s01 = luma(tex(v_pos + vec2(-k, 0.0)));
    float s21 = luma(tex(v_pos + vec2(k, 0.0)));
    float s02 = luma(tex(v_pos + vec2(-k, k)));
    float s12 = luma(tex(v_pos + vec2(0.0, k)));
    float s22 = luma(tex(v_pos + vec2(k, k)));
    float gx = (s20 + 2.0 * s21 + s22) - (s00 + 2.0 * s01 + s02);
    float gy = (s02 + 2.0 * s12 + s22) - (s00 + 2.0 * s10 + s20);
    float edge = clamp(length(vec2(gx, gy)) * 1.6, 0.0, 1.0);
    float fill = 1.0 - smoothstep(0.0, 0.4, lt);
    float glow = smoothstep(0.0, 0.25, lt) * (1.0 - smoothstep(0.55, 1.0, lt));
    float flick = 0.85 + 0.15 * sin(u_t * 90.0 + v_pos.y * 0.05);
    vec3 col = c * fill + u_accent * (edge * glow * 1.6 * flick)
            + vec3(edge * edge * edge * glow * 0.6);
    gl_FragColor = vec4(min(col, vec3(1.0)), 1.0);
}
"""

    const val HALFTONE_FRAGMENT_SHADER = FX_HEADER + """
void main() {
    vec3 c = tex(v_pos);
    if (u_t <= 0.0) {
        gl_FragColor = vec4(c, 1.0);
        return;
    }
    float g = max(6.0, u_min_dim / 46.0);
    vec2 q = vec2(0.8660254 * v_pos.x + 0.5 * v_pos.y,
            -0.5 * v_pos.x + 0.8660254 * v_pos.y) / g;
    vec2 cell = floor(q) + 0.5;
    vec2 center = vec2(0.8660254 * cell.x - 0.5 * cell.y,
            0.5 * cell.x + 0.8660254 * cell.y) * g;
    float lt = clamp((u_t - radialAt(center) * 0.4) / 0.6, 0.0, 1.0);
    if (lt <= 0.0) {
        gl_FragColor = vec4(c, 1.0);
        return;
    }
    if (lt >= 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 cc = tex(center);
    float l = luma(cc);
    float radius = (0.15 + 0.85 * sqrt(l)) * 0.62
            * (1.0 - smoothstep(0.35, 1.0, lt));
    float aa = 1.2 / g;
    float dist = length(fract(q) - 0.5);
    float mask = 1.0 - smoothstep(radius - aa, radius + aa, dist);
    vec3 ink = mix(cc, u_accent * (0.35 + 0.9 * l), 0.55)
            * (mask * (1.0 - smoothstep(0.85, 1.0, lt)));
    vec3 col = mix(c, min(ink, vec3(1.0)), smoothstep(0.0, 0.3, lt));
    gl_FragColor = vec4(col, 1.0);
}
"""

    const val FLASH_FRAGMENT_SHADER = FX_HEADER + """
void main() {
    vec3 c = tex(v_pos);
    if (u_t <= 0.0) {
        gl_FragColor = vec4(c, 1.0);
        return;
    }
    float lt = clamp((u_t - radialAt(v_pos) * 0.3) / 0.7, 0.0, 1.0);
    float expo = smoothstep(0.0, 0.4, lt);
    vec3 col = 1.0 - pow(max(1.0 - c, vec3(0.0)), vec3(1.0 + 7.0 * expo));
    col = mix(col, vec3(1.0), expo * expo);
    col = mix(col, u_accent, smoothstep(0.4, 0.7, lt));
    float r = length(v_pos - u_anchor) / u_min_dim;
    float pop = sin(clamp(u_t / 0.6, 0.0, 1.0) * 3.14159265);
    col += u_accent * (exp(-r * 3.0) * pop * 0.5);
    col *= 1.0 - smoothstep(0.55, 1.0, lt);
    gl_FragColor = vec4(min(col, vec3(1.0)), 1.0);
}
"""

    const val THERMAL_FRAGMENT_SHADER = FX_HEADER + """
vec3 thermal(float h) {
    vec3 a = mix(vec3(0.0), vec3(0.32, 0.0, 0.45), smoothstep(0.0, 0.2, h));
    a = mix(a, vec3(0.85, 0.05, 0.25), smoothstep(0.2, 0.45, h));
    a = mix(a, vec3(1.0, 0.5, 0.0), smoothstep(0.45, 0.7, h));
    a = mix(a, vec3(1.0, 0.92, 0.3), smoothstep(0.7, 0.88, h));
    return mix(a, vec3(1.0), smoothstep(0.88, 1.0, h));
}
void main() {
    vec3 c = tex(v_pos);
    float lt = clamp((u_t - radialAt(v_pos) * 0.3) / 0.7, 0.0, 1.0);
    if (lt <= 0.0) {
        gl_FragColor = vec4(c, 1.0);
        return;
    }
    if (lt >= 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float cool = smoothstep(0.25, 1.0, lt);
    vec2 np = v_pos / (u_min_dim * 0.02) + vec2(0.0, u_t * 6.0);
    float shimmer = (vnoise(np) - 0.5) * 0.06;
    float heat = max((luma(c) * 0.85 + 0.15 + shimmer) * (1.0 - cool), 0.0);
    gl_FragColor = vec4(mix(c, thermal(heat), smoothstep(0.0, 0.3, lt)), 1.0);
}
"""

    const val PEEL_FRAGMENT_SHADER = FX_HEADER + """
void main() {
    float s = dot(v_pos - u_corner, u_dir);
    float x = s - u_front;
    float r = u_radius;
    if (x >= r) {
        float shadow = 1.0 - 0.45 * (1.0 - smoothstep(0.0, r * 1.5, x - r));
        gl_FragColor = vec4(tex(v_pos) * shadow, 1.0);
        return;
    }
    if (x <= -r) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float phi = 3.14159265 - asin(clamp(x / r, -1.0, 1.0));
    float u = u_front - r * phi;
    if (u < 0.0) {
        gl_FragColor = vec4(x > 0.0 ? tex(v_pos) * 0.55 : vec3(0.0), 1.0);
        return;
    }
    vec3 c = tex(v_pos + (u - s) * u_dir);
    float shade = 0.35 + 0.65 * (-cos(phi));
    c = c * shade * 0.9 + u_accent * (0.1 * shade);
    gl_FragColor = vec4(min(c, vec3(1.0)), 1.0);
}
"""

    const val RIPPLE_FRAGMENT_SHADER = FX_HEADER + """
void main() {
    vec2 dv = v_pos - u_anchor;
    float r = length(dv);
    float rn = r / (u_min_dim * u_max_r);
    float front = u_t * 1.6;
    if (rn >= front) {
        gl_FragColor = vec4(tex(v_pos), 1.0);
        return;
    }
    float k = front - rn;
    float sink = 1.0 - smoothstep(0.0, 0.5, k);
    if (sink <= 0.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 dir = r > 0.0001 ? dv / r : vec2(0.0);
    float amp = u_min_dim * 0.018 * exp(-k * 2.5) * smoothstep(0.0, 0.04, k);
    float ph = rn * 46.0 - u_t * 30.0;
    vec3 c = tex(v_pos + dir * (sin(ph) * amp));
    float spec = pow(max(cos(ph), 0.0), 6.0) * exp(-k * 3.0) * 0.35
            * smoothstep(0.0, 0.04, k);
    c = (c + mix(vec3(1.0), u_accent, 0.5) * spec) * sink;
    gl_FragColor = vec4(min(c, vec3(1.0)), 1.0);
}
"""

    const val SHATTER_VERTEX_SHADER = """
uniform mat4 u_proj;
uniform vec2 u_anchor;
uniform float u_min_dim;
uniform float u_max_r;
uniform float u_t;
attribute vec2 a_pos;
attribute vec2 a_center;
attribute vec2 a_rand;
attribute vec3 a_edge;
varying vec2 v_src;
varying vec3 v_edge;
varying float v_shade;
varying float v_crack;
void main() {
    float d = length(a_center - u_anchor) / (u_min_dim * u_max_r);
    d = clamp(d, 0.0, 1.0);
    float lp = clamp((u_t - (0.12 + d * 0.38 + a_rand.x * 0.1)) / 0.4, 0.0, 1.0);
    float ang = (a_rand.y - 0.5) * 3.0 * lp * lp;
    float ca = cos(ang);
    float sa = sin(ang);
    vec2 off = a_pos - a_center;
    off = vec2(off.x * ca - off.y * sa, off.x * sa + off.y * ca)
            * (1.0 - 0.55 * lp);
    vec2 away = a_center - u_anchor;
    float al = length(away);
    vec2 push = al > 0.001 ? away / al : vec2(0.0);
    vec2 pos = a_center + off
            + push * (u_min_dim * (0.03 + 0.12 * a_rand.y) * lp);
    v_src = a_pos;
    v_edge = a_edge;
    v_shade = (1.0 - lp) * (1.0 - 0.25 * lp);
    v_crack = smoothstep(d * 0.35, d * 0.35 + 0.1, u_t) * (1.0 - lp);
    gl_Position = u_proj * vec4(pos, 0.0, 1.0);
}
"""

    const val SHATTER_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
""" + FRAGMENT_PRECISION + """
uniform samplerExternalOES u_texture;
uniform mat4 u_screen_to_tex;
uniform vec2 u_res;
uniform vec3 u_accent;
varying vec2 v_src;
varying vec3 v_edge;
varying float v_shade;
varying float v_crack;
void main() {
    vec2 n = clamp(v_src / u_res, 0.0, 1.0);
    vec3 c = texture2D(u_texture, (u_screen_to_tex * vec4(n, 0.0, 1.0)).xy).rgb;
    c *= v_shade;
    if (v_crack > 0.0) {
        float e = min(min(v_edge.x, v_edge.y), v_edge.z);
        float line = (1.0 - smoothstep(0.6, 1.8, e)) * v_crack;
        float glint = (1.0 - smoothstep(1.8, 6.0, e)) * v_crack * 0.25;
        c += vec3(line * 0.85) + u_accent * glint;
    }
    gl_FragColor = vec4(min(c, vec3(1.0)), 1.0);
}
"""

    const val WAKE_FRAGMENT_SHADER = FRAGMENT_PRECISION + """
uniform vec2 u_res;
uniform vec2 u_anchor;
uniform float u_min_dim;
uniform float u_max_r;
uniform float u_t;
uniform float u_mode;
uniform float u_feather;
uniform vec3 u_accent;
uniform vec2 u_corner;
uniform vec2 u_dir;
uniform float u_front;
uniform float u_radius;
uniform float u_collapse;
uniform float u_suction;
uniform float u_swirl;
uniform float u_horizon;
uniform float u_glow;
uniform float u_brightness;
varying vec2 v_pos;
vec4 iris() {
    float d = distance(v_pos, u_anchor);
    return vec4(0.0, 0.0, 0.0, smoothstep(u_front - u_feather, u_front, d));
}
vec4 hole() {
    if (u_brightness <= 0.0001) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    vec2 p = (v_pos - u_anchor) / u_min_dim;
    float dist = length(p);
    float rn = dist / u_max_r;
    float invScale = 1.0 / max(1.0 - u_collapse, 0.0001);
    float grav = 1.0 + 1.15 * u_suction * exp(-2.2 * rn);
    vec2 q = p * (invScale * grav);
    q.y *= 1.0 + 0.75 * u_suction * exp(-2.0 * abs(p.x));
    float angle = u_swirl * exp(-1.6 * rn);
    float ca = cos(angle);
    float sa = sin(angle);
    q = vec2(q.x * ca - q.y * sa, q.x * sa + q.y * ca);
    vec2 srcNorm = (u_anchor + q * u_min_dim) / u_res;
    vec2 edgeDist = min(srcNorm, 1.0 - srcNorm);
    float minEdge = min(edgeDist.x, edgeDist.y);
    float mask = (u_feather <= 0.0)
            ? step(0.0, minEdge)
            : smoothstep(0.0, u_feather, minEdge);
    float horizon = (u_horizon <= 0.0) ? 1.0 : smoothstep(0.0, u_horizon, dist);
    float visible = mask * horizon * u_brightness;
    float rim = 0.0;
    if (u_glow > 0.0001) {
        float rimDist = (dist - u_horizon * 1.35) / 0.04;
        rim = exp(-rimDist * rimDist) * u_glow;
    }
    return vec4(vec3(rim), 1.0 - visible);
}
vec4 peel() {
    float s = dot(v_pos - u_corner, u_dir);
    float x = s - u_front;
    float r = u_radius;
    if (x >= r) {
        return vec4(0.0, 0.0, 0.0, 0.45 * (1.0 - smoothstep(0.0, r * 1.5, x - r)));
    }
    if (x <= -r) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float phi = 3.14159265 - asin(clamp(x / r, -1.0, 1.0));
    if (u_front - r * phi < 0.0) {
        return x > 0.0 ? vec4(0.0, 0.0, 0.0, 0.45) : vec4(0.0, 0.0, 0.0, 1.0);
    }
    float shade = 0.35 + 0.65 * (-cos(phi));
    return vec4(u_accent * (0.1 * shade), 1.0 - shade * 0.9);
}
vec4 ripple() {
    vec2 dv = v_pos - u_anchor;
    float rn = length(dv) / (u_min_dim * u_max_r);
    float front = u_t * 1.6;
    if (rn >= front) {
        return vec4(0.0);
    }
    float k = front - rn;
    float sink = 1.0 - smoothstep(0.0, 0.5, k);
    if (sink <= 0.0) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float ph = rn * 46.0 - u_t * 30.0;
    float spec = pow(max(cos(ph), 0.0), 6.0) * exp(-k * 3.0) * 0.35
            * smoothstep(0.0, 0.04, k);
    return vec4(mix(vec3(1.0), u_accent, 0.5) * (spec * sink), 1.0 - sink);
}
void main() {
    if (u_mode < 0.5) {
        gl_FragColor = iris();
    } else if (u_mode < 1.5) {
        gl_FragColor = hole();
    } else if (u_mode < 2.5) {
        gl_FragColor = peel();
    } else {
        gl_FragColor = ripple();
    }
}
"""
}
