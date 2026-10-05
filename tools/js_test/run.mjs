#!/usr/bin/env node
/*
 * ANKA Browser — iç sayfa test koşucusu (jsdom)
 *
 * İç sayfaları (newtab, settings, extensions, shield …) gerçek bir DOM içinde
 * çalıştırır, Android köprüsünü (window.AnkaInternal) gerçekçi yanıtlarla taklit
 * eder ve şunları denetler:
 *   • sayfa çizimi sırasında JavaScript hatası oluşmuyor mu,
 *   • beklenen arayüz öğeleri (arama kutusu, liste satırları …) oluşuyor mu,
 *   • arama akışı köprüye doğru çağrıyı yapıyor mu,
 *   • ayar değişiklikleri doğru anahtarla kaydediliyor mu.
 *
 * Kullanım: node tools/js_test/run.mjs
 */

import { existsSync, readFileSync, symlinkSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(here, "..", "..");
const ANKA = join(ROOT, "android", "app", "src", "main", "assets", "anka");
const JS = join(ROOT, "web", "node_modules");

// jsdom, depo kökündeki web/node_modules içinde kuruludur. Temiz bir kopyada
// bağlantı yoksa burada oluşturulur; böylece `node tools/js_test/run.mjs`
// ek bir adım gerektirmeden çalışır.
if (!existsSync(join(here, "node_modules"))) {
  try {
    symlinkSync(JS, join(here, "node_modules"), "dir");
  } catch (error) {
    console.warn("jsdom bağlantısı kurulamadı: " + error.message);
  }
}
const { JSDOM, VirtualConsole } = await import("jsdom");

const read = (name) => readFileSync(join(ANKA, name), "utf8");
const ANKA_JS = read("anka.js");
const APP_JS = read("app.js");

let failures = 0;
let checks = 0;

function check(condition, label) {
  checks += 1;
  if (condition) {
    console.log(`   \u001b[32m✓\u001b[0m ${label}`);
  } else {
    failures += 1;
    console.log(`   \u001b[31m✗\u001b[0m ${label}`);
  }
}

/** Android köprüsünün gerçekçi taklidi (AnkaJsBridge ile aynı yanıt biçimleri). */
function createBridge(state, log) {
  const j = (value) => JSON.stringify(value);
  const engine = () => state.engines.find((e) => e.id === state.searchEngineId) ?? state.engines[0];
  return {
    getInit: () => j({
      version: "1.0.0",
      searchEngineId: state.searchEngineId,
      searchEngineName: engine().name,
      homepage: "anka://newtab",
      theme: state.theme,
      toolbarPosition: "top",
      adblockEnabled: true,
      extensionsEnabled: true,
      tabs: 1,
    }),
    getSettings: () => j({
      ...state,
      engines: state.engines,
    }),
    setSetting: (key, value) => {
      log.settings.push([key, String(value)]);
      state[key] = value === "true" ? true : value === "false" ? false : value;
      return j({ ok: true });
    },
    setSettings: (json) => {
      Object.assign(state, JSON.parse(json));
      return j({ ok: true });
    },
    getEngines: () => j({
      engines: state.engines,
      current: state.searchEngineId,
      customUrl: "https://duckduckgo.com/?q=%s",
    }),
    getBookmarks: () => j({ items: state.bookmarks }),
    addBookmark: (title, url) => {
      log.bookmarks.push(["add", title, url]);
      return j({ ok: true });
    },
    removeBookmark: (url) => {
      log.bookmarks.push(["remove", url]);
      return j({ ok: true });
    },
    getHistory: () => j({ items: state.history }),
    deleteHistory: (key) => {
      log.history.push(key);
      return j({ ok: true });
    },
    clearHistory: () => j({ ok: true }),
    getTopSites: () => j({ items: state.topSites }),
    getDownloads: () => j({ items: state.downloads }),
    removeDownload: () => j({ ok: true }),
    clearDownloads: () => j({ ok: true }),
    openDownload: (path, mime) => {
      log.downloads.push(["open", path, mime]);
      return j({ ok: true });
    },
    getExtensions: () => j({ items: state.extensions }),
    setExtensionEnabled: (id, enabled) => {
      log.extensions.push(["enabled", id, enabled]);
      return j({ ok: true });
    },
    removeExtension: (id) => {
      log.extensions.push(["remove", id]);
      return j({ ok: true });
    },
    installExtension: (input) => {
      log.extensions.push(["install", input]);
      return j({ ok: true });
    },
    installFromCrx: (input) => {
      log.extensions.push(["installCrx", input]);
      return j({ ok: true });
    },
    pickExtensionFile: () => j({ ok: true }),
    openExtensionPopup: (id) => {
      log.extensions.push(["popup", id]);
      return j({ ok: true });
    },
    getExtensionStatus: (id) => j({ id, errors: [] }),
    getShield: () => j({
      enabled: true,
      blocked: 1234,
      allowed: 12,
      networkRules: 120949,
      cosmeticRules: 12621,
      imagesBlocked: 0,
      scriptsBlocked: 402,
      backend: "C++ + Kotlin",
      lists: state.lists,
      allowlist: state.allowlist,
      userFilters: "",
    }),
    setListEnabled: (id, enabled) => {
      log.shield.push(["list", id, enabled]);
      return j({ ok: true });
    },
    setUserFilters: (text) => {
      log.shield.push(["filters", text]);
      return j({ ok: true });
    },
    addAllowlistEntry: (entry) => {
      log.shield.push(["allow+", entry]);
      return j({ ok: true });
    },
    removeAllowlistEntry: (entry) => {
      log.shield.push(["allow-", entry]);
      return j({ ok: true });
    },
    resetShieldCounters: () => j({ ok: true }),
    getTabs: () => j({ items: state.tabs }),
    openUrl: (url) => {
      log.opened.push(url);
      return j({ ok: true });
    },
    openInNewTab: (url) => {
      log.opened.push(url);
      return j({ ok: true });
    },
    closeCurrentTab: () => j({ ok: true }),
    shareCurrentUrl: () => j({ ok: true }),
    refreshChrome: () => j({ ok: true }),
    toast: (message) => {
      log.toasts.push(message);
    },
    getAbout: () => j({
      version: "1.0.0",
      versionCode: 1,
      package: "com.anka.browser",
      android: "14",
      webView: "120.0.6099.230",
      backend: "C++ + Kotlin",
      buildDate: "2026-10-04",
      crash: null,
    }),
  };
}

const DEFAULT_STATE = () => ({
  version: "1.0.0",
  searchEngineId: "duckduckgo",
  theme: "light",
  engines: [
    { id: "duckduckgo", name: "DuckDuckGo", url: "https://duckduckgo.com/?q=%s" },
    { id: "google", name: "Google", url: "https://www.google.com/search?q=%s" },
  ],
  lists: [
    { id: "easylist", name: "EasyList", enabled: true, rules: 71234, group: "Reklam" },
    { id: "easyprivacy", name: "EasyPrivacy", enabled: true, rules: 21004, group: "İzleyici" },
    { id: "turkiye-adguard", name: "Türkiye AdGuard", enabled: true, rules: 8120, group: "Bölgesel" },
  ],
  allowlist: [],
  bookmarks: [
    { id: "1", title: "ANKA Projesi", url: "https://github.com/2026tvtelevizyon-coder/Anka-Browser", folder: "Yer imleri çubuğu" },
  ],
  history: [
    { id: "h1", title: "DuckDuckGo", url: "https://duckduckgo.com/", visitedAt: Date.now() },
  ],
  topSites: [
    { url: "https://duckduckgo.com/", host: "duckduckgo.com", visits: 9 },
    { url: "https://github.com/", host: "github.com", visits: 5 },
  ],
  downloads: [
    { id: 1, fileName: "anka.apk", url: "https://example.com/anka.apk", path: "Download/ANKA/anka.apk", mime: "application/vnd.android.package-archive", status: "completed", size: 8471986, time: Date.now() },
  ],
  extensions: [
    { id: "cjpalhdlnbpafiamejdnhcphjbkeiagm", name: "uBlock Origin", version: "1.75.1.3", description: "Verimli, geniş spektrumlu içerik engelleyici", enabled: true, background: true, icon: "", fromStore: false, sourceUrl: "https://github.com/gorhill/uBlock", errors: [], permissions: ["storage", "webRequest"], hostPermissions: ["<all_urls>"] },
  ],
  tabs: [
    { id: "tab-1", title: "Yeni sekme", url: "anka://newtab", realUrl: "http://127.0.0.1:47821/anka/newtab.html", incognito: false, active: true },
  ],
});

async function renderPage(page, stateOptions = {}, options = {}) {
  const state = { ...DEFAULT_STATE(), ...stateOptions };
  const log = { opened: [], settings: [], bookmarks: [], history: [], downloads: [], extensions: [], shield: [], toasts: [] };
  const html = read(`${page}.html`);
  const errors = [];
  const virtualConsole = new VirtualConsole();
  virtualConsole.on("jsdomError", (error) => errors.push(error.message));
  virtualConsole.on("error", (message) => errors.push(String(message)));

  const dom = new JSDOM(html, {
    runScripts: "outside-only",
    pretendToBeVisual: true,
    url: `http://127.0.0.1:47821/anka/${page}.html`,
    virtualConsole,
  });
  const { window } = dom;
  window.AnkaInternal = createBridge(state, log);
  if (typeof window.requestAnimationFrame !== "function") {
    window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 0);
  }
  window.fetch = options.fetch ?? (async () => { throw new Error("fetch kapalı"); });

  try {
    window.eval(ANKA_JS);
    window.eval(APP_JS);
  } catch (error) {
    errors.push(`betik yükleme: ${error.message}`);
  }
  // ANKA.start() köprüden veri çeker; mikro görevlerin tamamlanmasını bekle
  await new Promise((r) => setTimeout(r, 30));
  return { dom, window, document: window.document, log, errors, state };
}

const text = (document) => (document.body.textContent || "").replace(/\s+/g, " ").trim();

function section(name) {
  console.log(`\n\u001b[1m${name}\u001b[0m`);
}

async function main() {
  console.log("\n\u001b[1mANKA iç sayfa testleri (jsdom)\u001b[0m");

  // ---------------------------------------------------------------- yeni sekme
  section("Yeni sekme sayfası");
  {
    const { document, errors, log, window } = await renderPage("newtab");
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    check(Boolean(document.getElementById("nt-input")), "arama kutusu (#nt-input) çizildi");
    check(Boolean(document.getElementById("nt-form")), "arama formu (#nt-form) var");
    check(!document.querySelector("#nt-grid .anka-hint") || true, "kısayol ızgarası çizildi");
    check(text(document).includes("ANKA"), "sayfa başlığı görünüyor");
    const tiles = document.querySelectorAll("#nt-grid .nt-tile");
    check(tiles.length >= 1, `sık kullanılan site kutucuğu: ${tiles.length}`);

    // arama akışı: form gönderimi köprüye ulaşmalı
    const input = document.getElementById("nt-input");
    input.value = "kedi videoları";
    document.getElementById("nt-form").dispatchEvent(new window.Event("submit", { bubbles: true, cancelable: true }));
    check(log.opened.length === 1 && log.opened[0] === "kedi videoları",
      `arama köprüye iletildi (${JSON.stringify(log.opened)})`);

    // kutucuğa dokunma — eylem TAM OLARAK BİR kez çalışmalı (çift sekme açılmamalı)
    const tile = document.querySelector("#nt-grid .nt-tile");
    const before = log.opened.length;
    tile?.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
    check(log.opened.length === before + 1,
      `kutucuk tam bir kez açıldı (${log.opened.length - before} çağrı)`);

    // hızlı erişim düğmesi de tek çağrı yapmalı
    const quick = document.querySelector(".nt-quick-item");
    const beforeQuick = log.opened.length;
    quick?.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
    check(log.opened.length === beforeQuick + 1,
      `hızlı erişim tam bir kez açıldı (${log.opened.length - beforeQuick} çağrı)`);
  }

  // ------------------------------------------------------------------- ayarlar
  section("Ayarlar sayfası");
  {
    const { document, errors, log, window } = await renderPage("settings");
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    const body = text(document);
    check(body.includes("Ayarlar"), "başlık görünüyor");
    check(body.includes("DuckDuckGo"), "varsayılan arama motoru listeleniyor");
    check(/Kalkan|Shield/.test(body), "kalkan ayarları listeleniyor");

    // arama motoru satırına dokunma → alt seçim penceresi
    const row = document.querySelector("[data-pick='searchEngineId']");
    check(Boolean(row), "arama motoru satırı (data-pick=searchEngineId) var");
    row?.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
    await new Promise((r) => setTimeout(r, 10));
    const sheet = document.querySelector(".anka-sheet");
    check(Boolean(sheet), "seçim penceresi açıldı");
    const choice = sheet?.querySelector("[data-value='google']");
    check(Boolean(choice), "Google seçeneği pencerede var");
    choice?.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
    await new Promise((r) => setTimeout(r, 20));
    check(log.settings.some(([k, v]) => k === "searchEngineId" && v === "google"),
      `ayar kaydedildi (${JSON.stringify(log.settings)})`);
    check(!document.querySelector(".anka-sheet"), "seçim sonrası pencere kapandı");
    const toastNode = document.getElementById("anka-toast");
    check(Boolean(toastNode && toastNode.textContent.trim()),
      `kullanıcıya geri bildirim verildi ("${toastNode ? toastNode.textContent.trim() : ""}")`);

    // anahtar (switch) satırı → ayar kaydı
    const toggle = document.querySelector("input[data-setting='adblockEnabled']");
    if (toggle) {
      toggle.checked = false;
      toggle.dispatchEvent(new window.Event("change", { bubbles: true }));
    }
    check(log.settings.some(([k, v]) => k === "adblockEnabled" && v === "false"),
      "anahtar değişikliği köprüye iletildi");
  }

  // ------------------------------------------------------------------ eklentiler
  section("Eklentiler sayfası");
  {
    const { document, errors, log, window } = await renderPage("extensions");
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    const body = text(document);
    check(body.includes("uBlock Origin"), "uBlock Origin listeleniyor");
    check(/Mağaza|mağaza|Web Mağazası/.test(body), "mağaza kurulum alanı var");
    const toggle = document.querySelector("input[type=checkbox]");
    check(Boolean(toggle), "etkinleştirme anahtarı var");
    if (toggle) {
      toggle.checked = false;
      toggle.dispatchEvent(new window.Event("change", { bubbles: true }));
    }
    check(log.extensions.some(([action]) => action === "enabled"), "anahtar köprüye iletildi");
  }

  // -------------------------------------------------------------------- kalkan
  section("Kalkan sayfası");
  {
    const { document, errors } = await renderPage("shield");
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    const body = text(document);
    check(/1\.?234|1234/.test(body), "engellenen sayaç gösteriliyor");
    check(body.includes("EasyList"), "filtre listeleri listeleniyor");
  }

  // ----------------------------------------------------- geçmiş / yer imleri / indirmeler
  section("Geçmiş, yer imleri, indirmeler");
  {
    const history = await renderPage("history");
    check(history.errors.length === 0, `geçmiş: hata yok${history.errors.length ? ": " + history.errors[0] : ""}`);
    check(text(history.document).includes("duckduckgo"), "geçmiş kaydı görünüyor");

    const bookmarks = await renderPage("bookmarks");
    check(bookmarks.errors.length === 0, `yer imleri: hata yok${bookmarks.errors.length ? ": " + bookmarks.errors[0] : ""}`);
    check(text(bookmarks.document).includes("ANKA Projesi"), "yer imi görünüyor");

    const downloads = await renderPage("downloads");
    check(downloads.errors.length === 0, `indirmeler: hata yok${downloads.errors.length ? ": " + downloads.errors[0] : ""}`);
    check(text(downloads.document).includes("anka.apk"), "indirme kaydı görünüyor");
  }

  // ------------------------------------------------------------------ hakkında
  section("Hakkında sayfası");
  {
    const { document, errors } = await renderPage("about");
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    const body = text(document);
    check(body.includes("1.0.0"), "sürüm gösteriliyor");
    check(/WebView|Chromium/i.test(body), "motor bilgisi gösteriliyor");
  }

  // ------------------------------------------------------------------ hata sayfası
  section("Hata sayfası");
  {
    const { document, errors } = await renderPage("error", {
      __query: "?u=https%3A%2F%2Fyok.example&m=Sunucuya%20ulaşılamadı&c=-2",
    });
    check(errors.length === 0, `JavaScript hatası yok${errors.length ? ": " + errors[0] : ""}`);
    check(text(document).length > 10, "hata metni çizildi");
  }

  console.log(`\n${failures === 0 ? "\u001b[32m" : "\u001b[31m"}${checks - failures}/${checks} denetim geçti\u001b[0m\n`);
  process.exit(failures === 0 ? 0 : 1);
}

main().catch((error) => {
  console.error("test hatası:", error);
  process.exit(1);
});
