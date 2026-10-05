/**
 * ANKA Browser — Anka kuşu aurorası (WebGL)
 *
 * İç sayfaların arka planında ANKA paletindeki (kızıl → turuncu → amber)
 * akışkan bir aura çizer. Shader'lar `assets/anka/shaders/` altından,
 * ANKA'nın yerel kaynak sunucusundan (`/shaders/<ad>`) yüklenir.
 */

const VERTEX_URL = "/shaders/aurora.vert.glsl";
const FRAGMENT_URL = "/shaders/aurora.frag.glsl";

interface WebGLBuffers {
  readonly program: WebGLProgram;
  readonly position: number;
  readonly resolution: WebGLUniformLocation | null;
  readonly time: WebGLUniformLocation | null;
  readonly intensity: WebGLUniformLocation | null;
  readonly fade: WebGLUniformLocation | null;
}

export class Aurora {
  private readonly canvas: HTMLCanvasElement;
  private readonly gl: WebGLRenderingContext | WebGL2RenderingContext;
  private readonly buffer: WebGLBuffer | null;
  private state: WebGLBuffers | null = null;
  private frame = 0;
  private startedAt = performance.now();
  private running = false;

  constructor(canvas: HTMLCanvasElement) {
    const context = (canvas.getContext("webgl2", { antialias: false, alpha: false })
      ?? canvas.getContext("webgl", { antialias: false, alpha: false })) as
      | WebGLRenderingContext
      | WebGL2RenderingContext
      | null;
    if (!context) throw new Error("WebGL bağlamı oluşturulamadı");
    this.canvas = canvas;
    this.gl = context;
    this.buffer = context.createBuffer();
    context.bindBuffer(context.ARRAY_BUFFER, this.buffer);
    context.bufferData(
      context.ARRAY_BUFFER,
      new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]),
      context.STATIC_DRAW,
    );
  }

  /** Shader'ları yere l kaynaktan yükleyip derler. */
  async load(): Promise<void> {
    const [vertexSource, fragmentSource] = await Promise.all([
      fetchText(VERTEX_URL),
      fetchText(FRAGMENT_URL),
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
      fade: gl.getUniformLocation(program, "u_fade"),
    };
  }

  resize(): void {
    const ratio = Math.min(globalThis.devicePixelRatio || 1, 2);
    const width = Math.max(1, Math.floor(this.canvas.clientWidth * ratio));
    const height = Math.max(1, Math.floor(this.canvas.clientHeight * ratio));
    if (this.canvas.width !== width || this.canvas.height !== height) {
      this.canvas.width = width;
      this.canvas.height = height;
    }
  }

  start(): void {
    if (this.running || !this.state) return;
    this.running = true;
    this.startedAt = performance.now();
    const tick = (): void => {
      if (!this.running) return;
      this.draw((performance.now() - this.startedAt) / 1000);
      this.frame = requestAnimationFrame(tick);
    };
    this.frame = requestAnimationFrame(tick);
  }

  stop(): void {
    this.running = false;
    if (this.frame) cancelAnimationFrame(this.frame);
  }

  private draw(seconds: number): void {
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
}

async function fetchText(url: string): Promise<string> {
  const response = await fetch(url, { cache: "force-cache" });
  if (!response.ok) throw new Error(`${url} yüklenemedi (${response.status})`);
  return response.text();
}

function compile(
  gl: WebGLRenderingContext | WebGL2RenderingContext,
  type: number,
  source: string,
): WebGLShader {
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
