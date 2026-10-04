/**
 * ANKA Browser — iç sayfa önyükleyicisi (TypeScript → JavaScript)
 *
 * Derleme çıktısı: android/app/src/main/assets/anka/generated/bootstrap.js
 * (esbuild IIFE, hedef ES2019 — Android WebView uyumlu).
 *
 * Görevleri:
 *   1. Yeni sekme sayfasına WebGL ile Anka kuşu aurası çizmek,
 *   2. Sayfa kaydırıldıkça shader yoğunluğunu kullanıcı girdisine bağlamak,
 *   3. WebGPU (WGSL) yolunun varlığını bildirmek (bilgi amaçlı).
 */

import { Aurora } from "./aurora";
import { detectEnv, type AnkaEnv } from "./env";

declare global {
  interface Window {
    AnkaShader?: {
      readonly env: AnkaEnv;
      readonly aurora: Aurora | null;
      refresh(): void;
    };
  }
}

const MOUNT_CLASS = "anka-aurora-canvas";

function mountCanvas(container: HTMLElement): HTMLCanvasElement {
  const existing = container.querySelector<HTMLCanvasElement>("." + MOUNT_CLASS);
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
    pointerEvents: "none",
  } satisfies Partial<CSSStyleDeclaration>);
  container.prepend(canvas);
  return canvas;
}

function containerForLogo(): HTMLElement | null {
  const logo = document.querySelector<HTMLElement>(".nt-logo");
  if (!logo) return null;
  const parent = logo.parentElement;
  if (!parent) return null;
  parent.style.position = parent.style.position || "relative";
  parent.style.overflow = "hidden";
  logo.style.position = "relative";
  logo.style.zIndex = "1";
  return parent;
}

async function boot(): Promise<void> {
  const env = detectEnv();
  let aurora: Aurora | null = null;

  if (document.body.dataset.page === "newtab" && env.webgl && !env.reducedMotion) {
    const container = containerForLogo();
    if (container) {
      try {
        aurora = new Aurora(mountCanvas(container));
        await aurora.load();
        aurora.start();
      } catch (error) {
        // Shader yüklenemezse CSS gradyanı devreye girer (anka.css .nt-logo::before)
        console.warn("[ANKA] aurora başlatılamadı:", error);
        aurora = null;
      }
    }
  }

  window.AnkaShader = {
    env,
    aurora,
    refresh(): void {
      aurora?.resize();
    },
  };

  document.addEventListener("visibilitychange", () => {
    if (document.hidden) aurora?.stop();
    else aurora?.start();
  });

  window.addEventListener("resize", () => aurora?.resize(), { passive: true });
}

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", () => void boot(), { once: true });
} else {
  void boot();
}
