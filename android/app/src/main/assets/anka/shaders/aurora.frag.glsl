/*
 * ANKA Browser — Anka kuşu aurorası (fragment shader, GLSL ES 1.00)
 *
 * Üç katmanlı akışkan gürültü ile lacivert zemin üzerinde sıcak turuncu/kızıl
 * auralar üretir. Renkler ANKA paletinden türetilir:
 *   #EA4335 (kızıl) · #FBBC04 (amber) · #FF6D00 (turuncu) · #1A0C0E (gece)
 */

precision mediump float;

uniform vec2  u_resolution;
uniform float u_time;
uniform float u_intensity;   // 0.0 – 1.0 (kullanıcı hareketi / tema etkisi)
uniform vec3  u_fade;        // sayfa arka plan rengiyle harmanlamak için

varying vec2 v_uv;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float value = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 5; i++) {
        value += amplitude * noise(p);
        p *= 2.02;
        amplitude *= 0.5;
    }
    return value;
}

void main() {
    vec2 uv = v_uv;
    float aspect = u_resolution.x / max(u_resolution.y, 1.0);
    vec2 p = vec2(uv.x * aspect, uv.y);

    float t = u_time * 0.06;
    float flow = fbm(p * 1.6 + vec2(t, -t * 0.7));
    float plume = fbm(p * 3.1 - vec2(t * 1.3, t * 0.4) + flow);

    // Kanat çırpışını andıran dikey dalga
    float wing = smoothstep(0.15, 0.95, uv.y + 0.25 * sin(uv.x * 6.2831 + t * 4.0));

    vec3 night = vec3(0.102, 0.047, 0.055);
    vec3 ember = vec3(1.000, 0.427, 0.000);   // #FF6D00
    vec3 flame = vec3(0.918, 0.263, 0.208);   // #EA4335
    vec3 amber = vec3(0.984, 0.737, 0.016);   // #FBBC04

    vec3 color = night;
    color = mix(color, flame, smoothstep(0.25, 0.85, plume) * 0.85);
    color = mix(color, ember, smoothstep(0.45, 1.00, flow * wing) * 0.75);
    color += amber * pow(max(flow - 0.55, 0.0), 2.0) * 1.4;

    // Kenarlara doğru sayfa arka planına yumuşak geçiş
    float vignette = smoothstep(0.0, 0.45, uv.y) * smoothstep(1.0, 0.55, uv.y);
    color = mix(u_fade, color, (0.35 + 0.65 * u_intensity) * vignette + 0.15);

    gl_FragColor = vec4(color, 1.0);
}
