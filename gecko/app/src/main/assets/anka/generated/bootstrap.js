/* ANKA Browser — üretilmiş dosya; kaynağı web/src/*.ts (npm run build) */
"use strict";
(() => {
  // src/aurora.ts
  var VERTEX_URL = "/shaders/aurora.vert.glsl";
  var FRAGMENT_URL = "/shaders/aurora.frag.glsl";
  var Aurora = class {
    constructor(canvas) {
      this.state = null;
      this.frame = 0;
      this.startedAt = performance.now();
      this.running = false;
      var _a;
      const context = (_a = canvas.getContext("webgl2", { antialias: false, alpha: false })) != null ? _a : canvas.getContext("webgl", { antialias: false, alpha: false });
      if (!context) throw new Error("WebGL bağlamı oluşturulamadı");
      this.canvas = canvas;
      this.gl = context;
      this.buffer = context.createBuffer();
      context.bindBuffer(context.ARRAY_BUFFER, this.buffer);
      context.bufferData(
        context.ARRAY_BUFFER,
        new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]),
        context.STATIC_DRAW
      );
    }
    /** Shader'ları yere l kaynaktan yükleyip derler. */
    async load() {
      const [vertexSource, fragmentSource] = await Promise.all([
        fetchText(VERTEX_URL),
        fetchText(FRAGMENT_URL)
      ]);
      const gl = this.gl;
      const program = gl.createProgram();
      if (!program) throw new Error("shader programı oluşturulamadı");
      gl.attachShader(program, compile(gl, gl.VERTEX_SHADER, vertexSource));
      gl.attachShader(program, compile(gl, gl.FRAGMENT_SHADER, fragmentSource));
      gl.linkProgram(program);
      if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
        throw new Error("shader bağlama hatası: " + String(gl.getProgramInfoLog(program)));
      }
      const position = gl.getAttribLocation(program, "a_position");
      gl.enableVertexAttribArray(position);
      gl.vertexAttribPointer(position, 2, gl.FLOAT, false, 0, 0);
      this.state = {
        program,
        position,
        resolution: gl.getUniformLocation(program, "u_resolution"),
        time: gl.getUniformLocation(program, "u_time"),
        intensity: gl.getUniformLocation(program, "u_intensity"),
        fade: gl.getUniformLocation(program, "u_fade")
      };
    }
    resize() {
      const ratio = Math.min(globalThis.devicePixelRatio || 1, 2);
      const width = Math.max(1, Math.floor(this.canvas.clientWidth * ratio));
      const height = Math.max(1, Math.floor(this.canvas.clientHeight * ratio));
      if (this.canvas.width !== width || this.canvas.height !== height) {
        this.canvas.width = width;
        this.canvas.height = height;
      }
    }
    start() {
      if (this.running || !this.state) return;
      this.running = true;
      this.startedAt = performance.now();
      const tick = () => {
        if (!this.running) return;
        this.draw((performance.now() - this.startedAt) / 1e3);
        this.frame = requestAnimationFrame(tick);
      };
      this.frame = requestAnimationFrame(tick);
    }
    stop() {
      this.running = false;
      if (this.frame) cancelAnimationFrame(this.frame);
    }
    draw(seconds) {
      const state = this.state;
      if (!state) return;
      const gl = this.gl;
      this.resize();
      gl.viewport(0, 0, this.canvas.width, this.canvas.height);
      gl.useProgram(state.program);
      if (state.resolution) gl.uniform2f(state.resolution, this.canvas.width, this.canvas.height);
      if (state.time) gl.uniform1f(state.time, seconds);
      if (state.intensity) gl.uniform1f(state.intensity, 1);
      if (state.fade) gl.uniform3f(state.fade, 0.102, 0.047, 0.055);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    }
  };
  async function fetchText(url) {
    const response = await fetch(url, { cache: "force-cache" });
    if (!response.ok) throw new Error(`${url} yüklenemedi (${response.status})`);
    return response.text();
  }
  function compile(gl, type, source) {
    const shader = gl.createShader(type);
    if (!shader) throw new Error("shader oluşturulamadı");
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
      const log = gl.getShaderInfoLog(shader);
      gl.deleteShader(shader);
      throw new Error("shader derleme hatası: " + String(log));
    }
    return shader;
  }

  // src/env.ts
  function detectWebGL(kind) {
    if (typeof document === "undefined") return false;
    try {
      const canvas = document.createElement("canvas");
      return Boolean(canvas.getContext(kind));
    } catch {
      return false;
    }
  }
  function detectEnv() {
    var _a;
    const nav = typeof navigator === "undefined" ? void 0 : navigator;
    const root = typeof document === "undefined" ? void 0 : document.documentElement;
    const anka = globalThis.ANKA;
    return {
      bridge: typeof (anka == null ? void 0 : anka.hasBridge) === "function" ? Boolean(anka.hasBridge()) : false,
      webgl: detectWebGL("webgl"),
      webgl2: detectWebGL("webgl2"),
      webgpu: Boolean(nav == null ? void 0 : nav.gpu),
      touch: typeof matchMedia === "function" ? matchMedia("(hover: none)").matches : false,
      reducedMotion: typeof matchMedia === "function" ? matchMedia("(prefers-reduced-motion: reduce)").matches : false,
      theme: (_a = root == null ? void 0 : root.dataset.theme) != null ? _a : "light"
    };
  }

  // src/bootstrap.ts
  var MOUNT_CLASS = "anka-aurora-canvas";
  function mountCanvas(container) {
    const existing = container.querySelector("." + MOUNT_CLASS);
    if (existing) return existing;
    const canvas = document.createElement("canvas");
    canvas.className = MOUNT_CLASS;
    canvas.setAttribute("aria-hidden", "true");
    Object.assign(canvas.style, {
      position: "absolute",
      inset: "0",
      width: "100%",
      height: "100%",
      display: "block",
      zIndex: "0",
      pointerEvents: "none"
    });
    container.prepend(canvas);
    return canvas;
  }
  function containerForLogo() {
    const logo = document.querySelector(".nt-logo");
    if (!logo) return null;
    const parent = logo.parentElement;
    if (!parent) return null;
    parent.style.position = parent.style.position || "relative";
    parent.style.overflow = "hidden";
    logo.style.position = "relative";
    logo.style.zIndex = "1";
    return parent;
  }
  async function boot() {
    const env = detectEnv();
    let aurora = null;
    if (document.body.dataset.page === "newtab" && env.webgl && !env.reducedMotion) {
      const container = containerForLogo();
      if (container) {
        try {
          aurora = new Aurora(mountCanvas(container));
          await aurora.load();
          aurora.start();
        } catch (error) {
          console.warn("[ANKA] aurora başlatılamadı:", error);
          aurora = null;
        }
      }
    }
    window.AnkaShader = {
      env,
      aurora,
      refresh() {
        aurora == null ? void 0 : aurora.resize();
      }
    };
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) aurora == null ? void 0 : aurora.stop();
      else aurora == null ? void 0 : aurora.start();
    });
    window.addEventListener("resize", () => aurora == null ? void 0 : aurora.resize(), { passive: true });
  }
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => void boot(), { once: true });
  } else {
    void boot();
  }
})();
