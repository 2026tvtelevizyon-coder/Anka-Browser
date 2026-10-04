#!/usr/bin/env node
/*
 * ANKA Browser — iç sayfa derleyicisi
 *
 * TypeScript kaynaklarını Android varlıklarına dönüştürür:
 *   web/src/*.ts             → assets/anka/generated/bootstrap.js  (esbuild IIFE)
 *   web/src/shaders/*.glsl   → assets/anka/shaders/*.glsl
 *   web/src/shaders/*.wgsl   → assets/anka/shaders/*.wgsl
 *
 * Ayrıca `tsc --noEmit` ile katı tip denetimi yapar; tip hatası varsa derleme
 * başarısız sayılır ve APK üretilmez.
 */

import { build } from "esbuild";
import { spawnSync } from "node:child_process";
import { cpSync, existsSync, mkdirSync, readdirSync, rmSync, statSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const ASSETS = resolve(here, "..", "android", "app", "src", "main", "assets", "anka");
const GENERATED = join(ASSETS, "generated");
const SHADER_OUT = join(ASSETS, "shaders");
const SHADER_IN = join(here, "src", "shaders");

function typecheck() {
  const tsc = join(here, "node_modules", "typescript", "bin", "tsc");
  if (!existsSync(tsc)) {
    console.warn("[anka-web] typescript bulunamadı, tip denetimi atlandı (npm install gerekli)");
    return;
  }
  const result = spawnSync(process.execPath, [tsc, "--noEmit", "--pretty", "false"], {
    cwd: here,
    stdio: "inherit",
  });
  if (result.status !== 0) {
    throw new Error("TypeScript tip denetimi başarısız");
  }
  console.log("[anka-web] tip denetimi geçti");
}

function copyShaders() {
  if (!existsSync(SHADER_IN)) return 0;
  mkdirSync(SHADER_OUT, { recursive: true });
  let count = 0;
  for (const name of readdirSync(SHADER_IN)) {
    if (!/\.(glsl|wgsl|vert|frag)$/.test(name)) continue;
    cpSync(join(SHADER_IN, name), join(SHADER_OUT, name));
    count += 1;
  }
  console.log(`[anka-web] ${count} shader kopyalandı → ${SHADER_OUT}`);
  return count;
}

async function bundle() {
  rmSync(GENERATED, { recursive: true, force: true });
  mkdirSync(GENERATED, { recursive: true });
  const result = await build({
    entryPoints: [join(here, "src", "bootstrap.ts")],
    outfile: join(GENERATED, "bootstrap.js"),
    bundle: true,
    format: "iife",
    target: ["es2019"],
    platform: "browser",
    charset: "utf8",
    legalComments: "none",
    minify: process.argv.includes("--minify"),
    sourcemap: false,
    logLevel: "warning",
    banner: {
      js: "/* ANKA Browser — üretilmiş dosya; kaynağı web/src/*.ts (npm run build) */",
    },
  });
  if (result.errors.length) throw new Error("esbuild hataları: " + result.errors.length);
  const size = statSync(join(GENERATED, "bootstrap.js")).size;
  console.log(`[anka-web] bootstrap.js üretildi (${(size / 1024).toFixed(1)} KB)`);
}

async function main() {
  typecheck();
  const shaders = copyShaders();
  await bundle();
  console.log(`[anka-web] tamam (${shaders} shader + bootstrap.js)`);
}

main().catch((error) => {
  console.error("[anka-web] hata:", error.message ?? error);
  process.exit(1);
});
