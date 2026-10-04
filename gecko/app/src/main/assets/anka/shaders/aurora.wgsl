// ANKA Browser — Anka kuşu aurorası (WGSL / WebGPU sürümü)
//
// Yukarıdaki GLSL sürümünün birebir eşdeğeridir; WebGPU destekleyen
// ortamlarda (navigator.gpu) kullanılmak üzere saklanır. Android WebView
// şu anda WebGPU sunmadığı için çalışma zamanında GLSL yolu seçilir.

struct Uniforms {
    resolution : vec2<f32>,
    time       : f32,
    intensity  : f32,
    fade       : vec3<f32>,
};

@group(0) @binding(0) var<uniform> u : Uniforms;

fn hash2(p : vec2<f32>) -> f32 {
    return fract(sin(dot(p, vec2<f32>(127.1, 311.7))) * 43758.5453123);
}

fn noise2(p : vec2<f32>) -> f32 {
    let i = floor(p);
    let f = fract(p);
    let u = f * f * (3.0 - 2.0 * f);
    let a = hash2(i);
    let b = hash2(i + vec2<f32>(1.0, 0.0));
    let c = hash2(i + vec2<f32>(0.0, 1.0));
    let d = hash2(i + vec2<f32>(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

fn fbm(p : vec2<f32>) -> f32 {
    var value = 0.0;
    var amplitude = 0.5;
    var point = p;
    for (var i = 0; i < 5; i = i + 1) {
        value = value + amplitude * noise2(point);
        point = point * 2.02;
        amplitude = amplitude * 0.5;
    }
    return value;
}

@fragment
fn fs_main(@location(0) uv : vec2<f32>) -> @location(0) vec4<f32> {
    let aspect = u.resolution.x / max(u.resolution.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);

    let t = u.time * 0.06;
    let flow = fbm(p * 1.6 + vec2<f32>(t, -t * 0.7));
    let plume = fbm(p * 3.1 - vec2<f32>(t * 1.3, t * 0.4) + flow);
    let wing = smoothstep(0.15, 0.95, uv.y + 0.25 * sin(uv.x * 6.2831 + t * 4.0));

    let night = vec3<f32>(0.102, 0.047, 0.055);
    let ember = vec3<f32>(1.000, 0.427, 0.000);
    let flame = vec3<f32>(0.918, 0.263, 0.208);
    let amber = vec3<f32>(0.984, 0.737, 0.016);

    var color = night;
    color = mix(color, flame, smoothstep(0.25, 0.85, plume) * 0.85);
    color = mix(color, ember, smoothstep(0.45, 1.00, flow * wing) * 0.75);
    color = color + amber * pow(max(flow - 0.55, 0.0), 2.0) * 1.4;

    let vignette = smoothstep(0.0, 0.45, uv.y) * smoothstep(1.0, 0.55, uv.y);
    color = mix(u.fade, color, (0.35 + 0.65 * u.intensity) * vignette + 0.15);

    return vec4<f32>(color, 1.0);
}
