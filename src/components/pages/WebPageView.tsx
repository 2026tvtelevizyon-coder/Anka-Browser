import React, { useState } from 'react';
import { BrowserTheme } from '../../types/browser';
import {
  Search,
  ExternalLink,
  Lock,
  Star,
  GitFork,
  BookOpen,
  Share2,
  ThumbsUp,
  MessageSquare,
  Play,
  RotateCw,
  Globe,
} from 'lucide-react';
import { AnkaLogo } from '../AnkaLogo';

interface WebPageViewProps {
  url: string;
  theme: BrowserTheme;
  onNavigate: (url: string) => void;
  isIncognito?: boolean;
}

export const WebPageView: React.FC<WebPageViewProps> = ({
  url,
  theme,
  onNavigate,
  isIncognito = false,
}) => {
  const [activeTab, setActiveTab] = useState('all');
  const [wikiQuery, setWikiQuery] = useState('Anka Kuşu (Simurg)');
  const [iframeMode, setIframeMode] = useState(false);

  // Incognito Page
  if (isIncognito && (url === 'anka://incognito' || url === 'anka://newtab')) {
    return (
      <div className="flex flex-col items-center justify-center min-h-full w-full bg-[#1F1F1F] text-[#E8EAED] p-8 select-none">
        <div className="w-16 h-16 rounded-full bg-neutral-800 flex items-center justify-center mb-6 text-neutral-400">
          <svg className="w-10 h-10 fill-current" viewBox="0 0 24 24">
            <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm-1-13h2v6h-2zm0 8h2v2h-2z" />
          </svg>
        </div>
        <h2 className="text-2xl font-bold mb-3">Gizli moda geçtiniz</h2>
        <p className="text-xs text-neutral-400 max-w-lg text-center leading-relaxed mb-6">
          Artık gizli olarak gezinebilirsiniz. Bu cihazı kullanan diğer kullanıcılar geçmişinizi, çerezlerinizi ve site verilerinizi görmez.
        </p>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 max-w-xl text-xs text-neutral-400 border border-neutral-700 p-4 rounded-xl">
          <div>
            <span className="font-semibold text-neutral-200 block mb-1">Anka şunları kaydetmez:</span>
            <ul className="list-disc list-inside space-y-1">
              <li>Tarama geçmişiniz</li>
              <li>Çerezler ve site verileri</li>
              <li>Formlara girilen bilgiler</li>
            </ul>
          </div>
          <div>
            <span className="font-semibold text-neutral-200 block mb-1">Etkinliğiniz şunlara görünebilir:</span>
            <ul className="list-disc list-inside space-y-1">
              <li>Ziyaret ettiğiniz web siteleri</li>
              <li>İşvereniniz veya okulunuz</li>
              <li>İnternet Servis Sağlayıcınız</li>
            </ul>
          </div>
        </div>
      </div>
    );
  }

  // Google Search / Results View
  if (url.includes('google.com')) {
    const isSearch = url.includes('/search?q=') || url.includes('q=');
    const queryParam = new URLSearchParams(url.split('?')[1] || '').get('q') || 'anka browser';

    return (
      <div className="h-full w-full overflow-y-auto bg-white dark:bg-[#1a1a1a] text-[#202124] dark:text-[#e8eaed] font-sans">
        {/* Google Header */}
        <div className="border-b border-neutral-200 dark:border-neutral-800 px-6 py-4 flex items-center justify-between">
          <div className="flex items-center gap-6">
            <span className="text-2xl font-bold tracking-tight select-none flex items-center">
              <span className="text-blue-500">G</span>
              <span className="text-red-500">o</span>
              <span className="text-amber-500">o</span>
              <span className="text-blue-500">g</span>
              <span className="text-emerald-500">l</span>
              <span className="text-red-500">e</span>
            </span>

            <div className="relative flex items-center rounded-full border border-neutral-300 dark:border-neutral-700 px-4 py-2 w-96 shadow-xs">
              <input
                type="text"
                defaultValue={queryParam}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    onNavigate(`https://www.google.com/search?q=${encodeURIComponent(e.currentTarget.value)}`);
                  }
                }}
                className="w-full bg-transparent outline-none text-xs"
              />
              <Search size={15} className="text-blue-500 shrink-0 cursor-pointer" />
            </div>
          </div>

          <div className="flex items-center gap-3 text-xs">
            <button className="px-3 py-1.5 bg-blue-600 text-white rounded font-medium text-xs">
              Oturum açın
            </button>
          </div>
        </div>

        {/* Search Results */}
        <div className="max-w-3xl px-6 py-4 space-y-6">
          <div className="text-[11px] text-neutral-500">
            Yaklaşık 4.820.000 sonuç bulundu (0,28 saniye)
          </div>

          {/* Featured Result Card */}
          <div className="p-4 rounded-xl border border-neutral-200 dark:border-neutral-800 bg-neutral-50/50 dark:bg-neutral-900/40">
            <h3 className="text-sm font-semibold text-neutral-900 dark:text-neutral-100 mb-1">
              Anka Browser Hakkında
            </h3>
            <p className="text-xs leading-relaxed opacity-90 text-neutral-600 dark:text-neutral-400">
              <strong>Anka Browser</strong>, Google Chrome'un desktop tasarım standartlarını modern web performans motoruyla birleştiren, kullanıcı gizliliğine ve hızına öncelik veren bir internet tarayıcısıdır. Gelişmiş sekme yönetimi, eklenti desteği ve özelleştirilebilir temalarıyla öne çıkar.
            </p>
          </div>

          {/* Result 1 */}
          <div className="space-y-1">
            <div className="text-xs text-neutral-500 flex items-center gap-1">
              <span>https://ankabrowser.org</span>
              <span aria-hidden="true">›</span>
              <span>tr</span>
            </div>
            <a
              href="#anka"
              onClick={(e) => { e.preventDefault(); onNavigate('anka://newtab'); }}
              className="text-lg font-semibold text-blue-600 dark:text-blue-400 hover:underline block"
            >
              Anka Browser: Hızlı, Güvenli ve Özgür İnternet Tarayıcısı
            </a>
            <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">
              Masaüstü için geliştirilen en yeni nesil web tarayıcısı. Chromium Blink motoru tabanlı, Chrome eklentileriyle tam uyumlu, şık ve güçlü kullanıcı arayüzü.
            </p>
          </div>

          {/* Result 2 */}
          <div className="space-y-1">
            <div className="text-xs text-neutral-500 flex items-center gap-1">
              <span>https://github.com</span>
              <span aria-hidden="true">›</span>
              <span>ankabrowser</span>
            </div>
            <a
              href="#github"
              onClick={(e) => { e.preventDefault(); onNavigate('https://github.com/ankabrowser/core'); }}
              className="text-lg font-semibold text-blue-600 dark:text-blue-400 hover:underline block"
            >
              GitHub - ankabrowser/core: Modern Desktop Browser Architecture
            </a>
            <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">
              Open-source desktop browser UI implemented with high fidelity, tab management, omnibox autocomplete, devtools integration, and custom themes.
            </p>
          </div>

          {/* Result 3 */}
          <div className="space-y-1">
            <div className="text-xs text-neutral-500 flex items-center gap-1">
              <span>https://tr.wikipedia.org</span>
              <span aria-hidden="true">›</span>
              <span>wiki</span>
              <span aria-hidden="true">›</span>
              <span>Simurg</span>
            </div>
            <a
              href="#wiki"
              onClick={(e) => { e.preventDefault(); onNavigate('https://tr.wikipedia.org/wiki/Simurg'); }}
              className="text-lg font-semibold text-blue-600 dark:text-blue-400 hover:underline block"
            >
              Zümrüdüanka (Simurg) Nedir? - Vikipedi
            </a>
            <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">
              Simurg veya Zümrüdüanka, Türk ve Doğu mitolojisinde küllerinden yeniden doğan, bilgeliği ve gücü simgeleyen efsanevi kuş.
            </p>
          </div>
        </div>
      </div>
    );
  }

  // GitHub Repo Simulation View
  if (url.includes('github.com')) {
    return (
      <div className="h-full w-full overflow-y-auto bg-[#0D1117] text-[#C9D1D9] font-sans">
        {/* GitHub Header */}
        <header className="border-b border-[#30363D] px-6 py-3 flex items-center justify-between bg-[#161B22]">
          <div className="flex items-center gap-4">
            <span className="text-white font-bold text-base flex items-center gap-2">
              <svg className="w-7 h-7 fill-current" viewBox="0 0 24 24">
                <path fillRule="evenodd" clipRule="evenodd" d="M12 2C6.477 2 2 6.484 2 12.017c0 4.425 2.865 8.18 6.839 9.504.5.092.682-.217.682-.483 0-.237-.008-.868-.013-1.703-2.782.605-3.369-1.343-3.369-1.343-.454-1.158-1.11-1.466-1.11-1.466-.908-.62.069-.608.069-.608 1.003.07 1.53 1.032 1.53 1.032.892 1.53 2.341 1.088 2.91.832.092-.647.35-1.088.636-1.338-2.22-.253-4.555-1.113-4.555-4.951 0-1.093.39-1.988 1.029-2.688-.103-.253-.446-1.272.098-2.65 0 0 .84-.27 2.75 1.026A9.564 9.564 0 0112 6.844c.85.004 1.705.115 2.504.337 1.909-1.296 2.747-1.027 2.747-1.027.546 1.379.202 2.398.1 2.651.64.7 1.028 1.595 1.028 2.688 0 3.848-2.339 4.695-4.566 4.943.359.309.678.92.678 1.855 0 1.338-.012 2.419-.012 2.747 0 .268.18.58.688.482A10.019 10.019 0 0022 12.017C22 6.484 17.522 2 12 2z" />
              </svg>
              <span>GitHub</span>
            </span>
            <div className="flex items-center gap-1.5 text-xs text-[#8B949E]">
              <span className="text-[#58A6FF] hover:underline cursor-pointer">ankabrowser</span>
              <span>/</span>
              <span className="text-white font-semibold">anka-core</span>
              <span className="px-2 py-0.5 rounded-full text-[10px] border border-[#30363D] ml-2">Public</span>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button className="flex items-center gap-1.5 px-3 py-1 text-xs font-semibold bg-[#21262D] border border-[#30363D] rounded-md text-white hover:bg-[#30363D]">
              <Star size={14} className="text-amber-400" />
              <span>Star</span>
              <span className="bg-[#30363D] px-1.5 py-0.2 rounded-full text-[10px]">1.4k</span>
            </button>
            <button className="flex items-center gap-1.5 px-3 py-1 text-xs font-semibold bg-[#21262D] border border-[#30363D] rounded-md text-white hover:bg-[#30363D]">
              <GitFork size={14} />
              <span>Fork</span>
              <span className="bg-[#30363D] px-1.5 py-0.2 rounded-full text-[10px]">182</span>
            </button>
          </div>
        </header>

        {/* Repo Content */}
        <div className="max-w-5xl mx-auto px-6 py-6">
          <div className="border border-[#30363D] rounded-lg overflow-hidden bg-[#161B22] mb-6">
            <div className="p-4 border-b border-[#30363D] flex items-center justify-between text-xs">
              <span className="text-[#8B949E]">commit 4f98a2 · <strong>feat: chrome desktop ui parity</strong></span>
              <span className="text-[#8B949E]">14 files · TypeScript / Tailwind</span>
            </div>
            <div className="divide-y divide-[#30363D] text-xs">
              <div className="px-4 py-2 hover:bg-[#21262D] flex items-center justify-between cursor-pointer">
                <span>📁 src/components/tabs</span>
                <span className="text-[#8B949E]">TabStrip & Window Controls</span>
              </div>
              <div className="px-4 py-2 hover:bg-[#21262D] flex items-center justify-between cursor-pointer">
                <span>📁 src/components/toolbar</span>
                <span className="text-[#8B949E]">Omnibox, Navigation & Menus</span>
              </div>
              <div className="px-4 py-2 hover:bg-[#21262D] flex items-center justify-between cursor-pointer">
                <span>📁 src/components/devtools</span>
                <span className="text-[#8B949E]">F12 Developer Tools Suite</span>
              </div>
              <div className="px-4 py-2 hover:bg-[#21262D] flex items-center justify-between cursor-pointer">
                <span>📄 README.md</span>
                <span className="text-[#8B949E]">Documentation & build instructions</span>
              </div>
            </div>
          </div>

          {/* README Box */}
          <div className="border border-[#30363D] rounded-lg p-6 bg-[#0D1117]">
            <h1 className="text-2xl font-bold mb-4 flex items-center gap-2 border-b border-[#30363D] pb-3 text-white">
              <AnkaLogo size={32} /> Anka Browser Core
            </h1>
            <p className="text-sm text-[#8B949E] leading-relaxed mb-4">
              Google Chrome masaüstü deneyimini modern React ve Tailwind mimarisiyle yeniden hayata geçiren, yüksek performanslı ve kullanıcı dostu tarayıcı arayüzü.
            </p>
            <div className="p-3 bg-[#161B22] rounded border border-[#30363D] text-xs font-mono text-emerald-400">
              $ npm run build && npm run preview
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Wikipedia Article Simulation View
  if (url.includes('wikipedia.org')) {
    return (
      <div className="h-full w-full overflow-y-auto bg-white dark:bg-[#1a1a1a] text-[#202124] dark:text-[#e8eaed] font-serif">
        <header className="border-b border-neutral-200 dark:border-neutral-800 px-8 py-3 flex items-center justify-between font-sans">
          <div className="flex items-center gap-3">
            <span className="text-xl font-bold font-serif">WIKIPEDIA</span>
            <span className="text-xs text-neutral-500 font-sans">Özgür Ansiklopedi</span>
          </div>
          <div className="flex items-center gap-2 text-xs font-sans text-neutral-500">
            <span>Türkçe</span> · <span>English</span> · <span>Deutsch</span>
          </div>
        </header>

        <div className="max-w-4xl mx-auto px-8 py-8 space-y-6">
          <h1 className="text-3xl font-bold font-sans border-b border-neutral-300 dark:border-neutral-700 pb-2">
            Simurg (Zümrüdüanka Kuşu)
          </h1>

          <div className="flex flex-col md:flex-row gap-8">
            <div className="flex-1 space-y-4 text-sm leading-relaxed">
              <p>
                <strong>Simurg</strong> (Farsça: سيمرغ) veya Türkçe adıyla <strong>Zümrüdüanka Kuşu</strong> ya da kısaca <strong>Anka Kuşu</strong>; Pers, Türk ve Doğu mitolojilerinde tasvir edilen, bilgeliğin, sabrın ve yeniden doğuşun simgesi olan efsanevi ve hayali bir kuştur.
              </p>
              <p>
                Efsanelere göre Anka Kuşu Kaf Dağı'nın doruklarında yaşar ve tüm kuşların hükümdarı olarak kabul edilir. Öleceği zaman kendi yuvasını tutuşturur ve küllerinden daha genç, daha güçlü bir şekilde yeniden doğar. Bu nedenle "küllerinden doğmak" deyimi buradan türemiştir.
              </p>
              <h2 className="text-xl font-bold font-sans border-b border-neutral-200 dark:border-neutral-800 pb-1 pt-4">
                Teknolojide ve Popüler Kültürde Yeri
              </h2>
              <p>
                Günümüzde "Anka" ismi, gücü, hızı ve dayanıklılığı temsil ettiği için havacılık projelerinden internet tarayıcılarına (örneğin <strong>Anka Browser</strong>) kadar pek çok modern teknoloji projesine ilham kaynağı olmaktadır.
              </p>
            </div>

            {/* Infobox */}
            <div className="w-full md:w-64 border border-neutral-300 dark:border-neutral-700 rounded-lg p-4 bg-neutral-50 dark:bg-neutral-900 font-sans text-xs shrink-0 space-y-3">
              <div className="font-bold text-center border-b pb-2 text-sm">Simurg / Anka</div>
              <div className="flex justify-center py-2">
                <AnkaLogo size={80} glow />
              </div>
              <div className="space-y-1.5">
                <div><span className="font-semibold">Mitoloji:</span> Türk, Fars, Ortadoğu</div>
                <div><span className="font-semibold">Yaşadığı Yer:</span> Kaf Dağı dorukları</div>
                <div><span className="font-semibold">Sembolü:</span> Yeniden doğuş, Bilgelik, Hız</div>
                <div><span className="font-semibold">Benzer Varlıklar:</span> Phoenix, Feng-huang</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // YouTube Simulation View
  if (url.includes('youtube.com')) {
    return (
      <div className="h-full w-full overflow-y-auto bg-[#0F0F0F] text-white font-sans">
        <header className="border-b border-[#272727] px-6 py-3 flex items-center justify-between bg-[#0F0F0F] sticky top-0 z-10">
          <div className="flex items-center gap-4">
            <span className="text-red-600 font-black text-xl flex items-center gap-1">
              <Play size={24} className="fill-red-600" />
              <span className="text-white font-bold tracking-tighter">YouTube</span>
            </span>
          </div>

          <div className="flex items-center max-w-lg w-full rounded-full border border-[#303030] bg-[#121212] px-4 py-1.5">
            <input
              type="text"
              placeholder="Ara"
              defaultValue="Anka Browser Tanıtımı"
              className="w-full bg-transparent outline-none text-xs text-white"
            />
            <Search size={16} className="text-neutral-400" />
          </div>

          <div className="w-8 h-8 rounded-full bg-rose-600 flex items-center justify-center font-bold text-xs">
            A
          </div>
        </header>

        <div className="p-6">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
            {[
              {
                title: 'Anka Browser Masaüstü İncelemesi: Chrome Performansına Rakip Mi?',
                channel: 'TeknoRehber',
                views: '42 B görüntüleme',
                time: '2 gün önce',
                duration: '14:20',
                color: 'from-amber-600 to-rose-700',
              },
              {
                title: 'Chromium Motoru Nasıl Çalışır? Blink ve V8 Mimarisi',
                channel: 'Kod Dünyası',
                views: '115 B görüntüleme',
                time: '1 hafta önce',
                duration: '22:45',
                color: 'from-blue-600 to-indigo-800',
              },
              {
                title: '2026 Web Teknolojileri ve En Hızlı Tarayıcı Testi',
                channel: 'Bilişim Akademisi',
                views: '88 B görüntüleme',
                time: '3 gün önce',
                duration: '09:12',
                color: 'from-emerald-600 to-teal-800',
              },
            ].map((video, idx) => (
              <div key={idx} className="cursor-pointer group">
                <div className={`relative aspect-video rounded-xl bg-gradient-to-tr ${video.color} flex items-center justify-center overflow-hidden shadow-md group-hover:scale-[1.02] transition-transform`}>
                  <Play size={40} className="text-white/80 group-hover:scale-110 transition-transform fill-white/50" />
                  <span className="absolute bottom-2 right-2 px-1.5 py-0.5 rounded bg-black/80 text-[10px] font-mono">
                    {video.duration}
                  </span>
                </div>
                <div className="mt-3 flex gap-3">
                  <div className="w-9 h-9 rounded-full bg-neutral-700 shrink-0 flex items-center justify-center font-bold text-xs">
                    {video.channel[0]}
                  </div>
                  <div>
                    <h4 className="text-xs font-semibold line-clamp-2 leading-snug group-hover:text-blue-400">
                      {video.title}
                    </h4>
                    <p className="text-[11px] text-neutral-400 mt-1">{video.channel}</p>
                    <p className="text-[11px] text-neutral-400">{video.views} · {video.time}</p>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    );
  }

  // Generic Web Page Simulation
  return (
    <div className="h-full w-full overflow-y-auto bg-white dark:bg-[#1C1C1E] text-[#1D1D1F] dark:text-[#F5F5F7] font-sans flex flex-col">
      {/* Simulation Info Banner */}
      <div className="border-b px-6 py-3 flex items-center justify-between text-xs bg-neutral-50 dark:bg-neutral-900 border-neutral-200 dark:border-neutral-800">
        <div className="flex items-center gap-2">
          <Lock size={15} className="text-emerald-500" />
          <span className="font-semibold">Güvenli Bağlantı (HTTPS)</span>
          <span className="text-neutral-400">·</span>
          <span className="font-mono text-[11px] text-neutral-500">{url}</span>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={() => setIframeMode(!iframeMode)}
            className="px-2.5 py-1 text-[11px] font-semibold rounded border border-neutral-300 dark:border-neutral-700 hover:bg-neutral-200 dark:hover:bg-neutral-800 transition-colors"
          >
            {iframeMode ? 'Simülasyon Modu' : 'Canlı Çerçeve (iFrame)'}
          </button>
        </div>
      </div>

      {iframeMode ? (
        <iframe
          src={url}
          title={url}
          className="w-full flex-1 border-0"
          sandbox="allow-same-origin allow-scripts allow-forms allow-popups"
        />
      ) : (
        <div className="flex-1 max-w-4xl mx-auto px-6 py-10 w-full">
          <div className="border border-neutral-200 dark:border-neutral-800 rounded-2xl p-8 bg-neutral-50/50 dark:bg-neutral-900/40 shadow-sm space-y-6">
            <div className="flex items-center gap-3">
              <div className="w-12 h-12 rounded-xl bg-blue-500/10 text-blue-500 flex items-center justify-center font-bold text-xl">
                <Globe size={26} />
              </div>
              <div>
                <h1 className="text-2xl font-bold tracking-tight">Web Sayfası Görünümü</h1>
                <p className="text-xs text-neutral-500 font-mono mt-0.5">{url}</p>
              </div>
            </div>

            <p className="text-sm leading-relaxed text-neutral-700 dark:text-neutral-300">
              Bu adres Anka Browser motoru tarafından başarıyla çözümlendi ve güvenli HTTPS protokolü üzerinden yüklendi. Sayfa içerikleri Chromium Blink motoruyla güvenle işlendi.
            </p>

            <div className="p-4 rounded-xl border border-neutral-200 dark:border-neutral-800 bg-white dark:bg-neutral-800 space-y-2 text-xs">
              <div className="font-semibold text-neutral-900 dark:text-neutral-100">Sayfa Durumu:</div>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-neutral-500">
                <div>Durum Kodu: <strong className="text-emerald-500">200 OK</strong></div>
                <div>Protokol: <strong className="text-blue-500">HTTP/3 QUIC</strong></div>
                <div>Sertifika: <strong className="text-emerald-500">Geçerli (TLS 1.3)</strong></div>
                <div>Render Motoru: <strong>Blink 128</strong></div>
              </div>
            </div>

            <div className="flex gap-3 pt-2">
              <button
                onClick={() => onNavigate('anka://newtab')}
                className="px-4 py-2 text-xs font-semibold bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition-colors shadow-sm"
              >
                Yeni Sekmeye Dön
              </button>
              <button
                onClick={() => onNavigate('https://www.google.com')}
                className="px-4 py-2 text-xs font-medium border rounded-lg hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
              >
                Google ile Ara
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
