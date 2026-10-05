/**
 * ANKA Browser — çalışma ortamı algılama (TypeScript)
 *
 * İç sayfalar hem Android WebView içinde hem de masaüstü önizlemelerinde
 * çalışabilir. Shader hattı hangi yolu kullanacağına burada karar verir.
 */

export interface AnkaEnv {
  /** Android WebView içindeki ANKA köprüsü var mı? */
  readonly bridge: boolean;
  /** WebGL (1 veya 2) kullanılabilir mi? */
  readonly webgl: boolean;
  /** WebGL2 bağlamı kullanılabilir mi? */
  readonly webgl2: boolean;
  /** WebGPU (navigator.gpu) kullanılabilir mi? — WGSL yolu. */
  readonly webgpu: boolean;
  /** Dokunmatik birincil girdi mi? */
  readonly touch: boolean;
  /** Kullanıcı hareket azaltma tercihi. */
  readonly reducedMotion: boolean;
  /** Sayfa içi tema (data-theme) değeri. */
  readonly theme: string;
}

interface NavigatorWithGpu extends Navigator {
  readonly gpu?: { requestAdapter(): Promise<unknown> };
}

function detectWebGL(kind: "webgl2" | "webgl"): boolean {
  if (typeof document === "undefined") return false;
  try {
    const canvas = document.createElement("canvas");
    return Boolean(canvas.getContext(kind));
  } catch {
    return false;
  }
}

export function detectEnv(): AnkaEnv {
  const nav = typeof navigator === "undefined" ? undefined : (navigator as NavigatorWithGpu);
  const root = typeof document === "undefined" ? undefined : document.documentElement;
  const anka = (globalThis as { ANKA?: { hasBridge?: unknown } }).ANKA;

  return {
    bridge: typeof anka?.hasBridge === "function" ? Boolean((anka.hasBridge as () => boolean)()) : false,
    webgl: detectWebGL("webgl"),
    webgl2: detectWebGL("webgl2"),
    webgpu: Boolean(nav?.gpu),
    touch: typeof matchMedia === "function" ? matchMedia("(hover: none)").matches : false,
    reducedMotion: typeof matchMedia === "function"
      ? matchMedia("(prefers-reduced-motion: reduce)").matches
      : false,
    theme: root?.dataset.theme ?? "light",
  };
}
