import React, { useState } from 'react';
import { BrowserTheme, ExtensionItem } from '../../types/browser';
import { Puzzle, Search, Trash2, ExternalLink, Shield, Check, Info } from 'lucide-react';

interface ExtensionsPageProps {
  theme: BrowserTheme;
  extensions: ExtensionItem[];
  onToggleExtension: (id: string) => void;
  onRemoveExtension: (id: string) => void;
  onNavigate: (url: string) => void;
}

export const ExtensionsPage: React.FC<ExtensionsPageProps> = ({
  theme,
  extensions,
  onToggleExtension,
  onRemoveExtension,
  onNavigate,
}) => {
  const [search, setSearch] = useState('');
  const [devMode, setDevMode] = useState(false);

  const filtered = extensions.filter(
    (ext) =>
      ext.name.toLowerCase().includes(search.toLowerCase()) ||
      ext.description.toLowerCase().includes(search.toLowerCase())
  );

  return (
    <div
      className="flex flex-col h-full w-full overflow-hidden text-sm"
      style={{ backgroundColor: theme.pageBg, color: theme.textPrimary }}
    >
      {/* Top Header */}
      <header
        className="flex items-center justify-between px-8 py-4 border-b select-none shrink-0"
        style={{
          backgroundColor: theme.toolbarBg,
          borderColor: theme.borderColor,
        }}
      >
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-lg bg-blue-500/10 text-blue-500 flex items-center justify-center">
            <Puzzle size={20} />
          </div>
          <div>
            <h1 className="font-bold text-base leading-none">Uzantılar</h1>
            <span className="text-[10px] text-neutral-500 font-mono">anka://extensions</span>
          </div>
        </div>

        <div
          className="relative flex items-center w-full max-w-md rounded-full border px-3 py-1.5"
          style={{
            backgroundColor: theme.omniboxBg,
            borderColor: theme.borderColor,
          }}
        >
          <Search size={15} className="text-neutral-400 mr-2 shrink-0" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Uzantılarda ara"
            className="w-full bg-transparent outline-none text-xs"
            style={{ color: theme.textPrimary }}
          />
        </div>

        <div className="flex items-center gap-2 text-xs">
          <span className="text-neutral-500">Geliştirici modu</span>
          <button
            onClick={() => setDevMode(!devMode)}
            className={`w-9 h-5 rounded-full p-0.5 transition-colors duration-200 cursor-pointer ${
              devMode ? 'bg-blue-600' : 'bg-neutral-300 dark:bg-neutral-700'
            }`}
          >
            <div
              className={`w-4 h-4 rounded-full bg-white transition-transform duration-200 ${
                devMode ? 'translate-x-4' : 'translate-x-0'
              }`}
            />
          </button>
        </div>
      </header>

      {/* Main Extension Cards Grid */}
      <div className="flex-1 overflow-y-auto p-8 max-w-6xl mx-auto w-full">
        <div className="flex items-center justify-between mb-6">
          <p className="text-xs text-neutral-500">
            Yüklü uzantılar web sayfalarına yeni özellikler ve kontroller ekler.
          </p>
          <button
            onClick={() => onNavigate('https://chromewebstore.google.com')}
            className="flex items-center gap-1.5 text-xs text-blue-500 hover:underline font-semibold"
          >
            <ExternalLink size={14} />
            <span>Chrome Web Mağazası'nı Aç</span>
          </button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {filtered.map((ext) => (
            <div
              key={ext.id}
              className="p-5 rounded-xl border flex flex-col justify-between shadow-xs transition-shadow hover:shadow-md"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
              }}
            >
              <div>
                <div className="flex items-start justify-between gap-3 mb-2">
                  <div className="flex items-center gap-3">
                    <span className="text-2xl p-2 rounded-lg bg-black/5 dark:bg-white/5">
                      {ext.icon}
                    </span>
                    <div>
                      <h3 className="font-semibold text-sm leading-snug">{ext.name}</h3>
                      <span className="text-[11px] text-neutral-400 font-mono">
                        v{ext.version}
                      </span>
                    </div>
                  </div>

                  {/* Toggle switch */}
                  <button
                    onClick={() => onToggleExtension(ext.id)}
                    className={`w-9 h-5 rounded-full p-0.5 transition-colors duration-200 cursor-pointer ${
                      ext.enabled ? 'bg-blue-600' : 'bg-neutral-300 dark:bg-neutral-700'
                    }`}
                  >
                    <div
                      className={`w-4 h-4 rounded-full bg-white transition-transform duration-200 ${
                        ext.enabled ? 'translate-x-4' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                <p className="text-xs text-neutral-500 dark:text-neutral-400 leading-relaxed mt-2 line-clamp-2">
                  {ext.description}
                </p>
              </div>

              <div
                className="flex items-center justify-between pt-4 mt-4 border-t"
                style={{ borderColor: theme.borderColor }}
              >
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => alert(`${ext.name} sürüm ${ext.version} - İzinler: Tüm web siteleri.`)}
                    className="px-3 py-1.5 text-xs font-medium border rounded-lg hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
                    style={{ borderColor: theme.borderColor }}
                  >
                    Ayrıntılar
                  </button>

                  {ext.canRemove && (
                    <button
                      onClick={() => onRemoveExtension(ext.id)}
                      className="flex items-center gap-1 px-3 py-1.5 text-xs font-medium text-red-500 border border-red-500/20 rounded-lg hover:bg-red-500/10 transition-colors"
                    >
                      <Trash2 size={13} />
                      <span>Kaldır</span>
                    </button>
                  )}
                </div>

                {ext.enabled ? (
                  <span className="text-[11px] text-emerald-500 font-medium flex items-center gap-1">
                    <Check size={13} /> Etkin
                  </span>
                ) : (
                  <span className="text-[11px] text-neutral-400 font-medium">Devre dışı</span>
                )}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
