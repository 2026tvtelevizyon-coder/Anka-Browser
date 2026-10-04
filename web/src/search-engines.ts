/**
 * ANKA Browser — arama motorları (TypeScript)
 *
 * Uygulamanın Kotlin tarafındaki `SearchEngines` tablosuyla birebir aynı
 * kimlikleri kullanır; iç sayfalar ayar ekranında bu listeyi gösterir ve
 * seçilen motor `AnkaBridge.setSetting("searchEngine", ...)` ile kaydedilir.
 */

export interface SearchEngine {
  readonly id: string;
  readonly name: string;
  readonly searchUrl: string;
  readonly suggestUrl?: string;
  readonly homeUrl: string;
}

export const DEFAULT_ENGINE_ID = "duckduckgo";

export const SEARCH_ENGINES: readonly SearchEngine[] = [
  {
    id: "duckduckgo",
    name: "DuckDuckGo",
    searchUrl: "https://duckduckgo.com/?q=%s&t=anka",
    suggestUrl: "https://duckduckgo.com/ac/?q=%s&type=list",
    homeUrl: "https://duckduckgo.com/",
  },
  {
    id: "google",
    name: "Google",
    searchUrl: "https://www.google.com/search?q=%s",
    suggestUrl: "https://suggestqueries.google.com/complete/search?client=firefox&q=%s",
    homeUrl: "https://www.google.com/",
  },
  {
    id: "bing",
    name: "Bing",
    searchUrl: "https://www.bing.com/search?q=%s",
    homeUrl: "https://www.bing.com/",
  },
  {
    id: "yandex",
    name: "Yandex",
    searchUrl: "https://yandex.com/search/?text=%s",
    homeUrl: "https://yandex.com/",
  },
  {
    id: "brave",
    name: "Brave Search",
    searchUrl: "https://search.brave.com/search?q=%s",
    homeUrl: "https://search.brave.com/",
  },
  {
    id: "startpage",
    name: "Startpage",
    searchUrl: "https://www.startpage.com/sp/search?query=%s",
    homeUrl: "https://www.startpage.com/",
  },
  {
    id: "ecosia",
    name: "Ecosia",
    searchUrl: "https://www.ecosia.org/search?q=%s",
    homeUrl: "https://www.ecosia.org/",
  },
  {
    id: "wikipedia",
    name: "Vikipedi (tr)",
    searchUrl: "https://tr.wikipedia.org/w/index.php?search=%s",
    homeUrl: "https://tr.wikipedia.org/",
  },
];

export function engineById(list: readonly SearchEngine[], id: string): SearchEngine {
  return list.find((engine) => engine.id === id) ?? list[0]!;
}

/** Arama kutusunu motorun URL şablonuna yerleştirir. */
export function applyTemplate(template: string, query: string): string {
  return template.replace("%s", encodeURIComponent(query));
}
