/*
 * ANKA Browser — iç sayfaların shader hattı (GLSL ES 1.00)
 *
 * Yeni sekme sayfasındaki Anka kuşu auralarını üretir. WebGL1 ve WebGL2
 * bağlamlarında birlikte çalışır (sürüm bildirimi yok → ES 1.00 uyumluluğu).
 */

attribute vec2 a_position;

varying vec2 v_uv;

void main() {
    v_uv = a_position * 0.5 + 0.5;
    gl_Position = vec4(a_position, 0.0, 1.0);
}
