import React, { useState } from 'react';
import { BrowserTheme, DownloadItem } from '../../types/browser';
import { Download, Search, Folder, File, CheckCircle2, Pause, Play, Trash2 } from 'lucide-react';

interface DownloadsPageProps {
  theme: BrowserTheme;
  downloads: DownloadItem[];
  onToggleStatus: (id: string) => void;
  onRemoveDownload: (id: string) => void;
  onClearDownloads: () => void;
}

export const DownloadsPage: React.FC<DownloadsPageProps> = ({
  theme,
  downloads,
  onToggleStatus,
  onRemoveDownload,
  onClearDownloads,
}) => {
  const [search, setSearch] = useState('');

  const filtered = downloads.filter((d) =>
    d.filename.toLowerCase().includes(search.toLowerCase())
  );

  return (
    <div
      className="flex h-full w-full overflow-hidden text-sm"
      style={{ backgroundColor: theme.pageBg, color: theme.textPrimary }}
    >
      {/* Sidebar */}
      <div
        className="w-64 shrink-0 border-r p-4 select-none"
        style={{
          borderColor: theme.borderColor,
          backgroundColor: theme.toolbarBg,
        }}
      >
        <div className="flex items-center gap-2 px-3 py-3 mb-4">
          <Download size={20} className="text-blue-500" />
          <h2 className="font-bold text-base">İndirilenler</h2>
        </div>

        <div className="space-y-1">
          <button className="w-full text-left px-3 py-2 rounded-lg text-xs font-semibold bg-blue-600/15 text-blue-600 dark:text-blue-400">
            Tüm İndirmeler
          </button>
          <button
            onClick={onClearDownloads}
            className="w-full flex items-center gap-2 px-3 py-2 rounded-lg text-xs font-semibold text-neutral-500 hover:text-red-500 hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
          >
            <Trash2 size={15} />
            <span>Listeyi Temizle</span>
          </button>
        </div>
      </div>

      {/* Main Downloads List */}
      <div className="flex-1 overflow-y-auto p-8 max-w-4xl">
        <div className="flex items-center justify-between gap-4 mb-6">
          <div
            className="relative flex items-center w-full max-w-md rounded-full border px-3 py-2"
            style={{
              backgroundColor: theme.omniboxBg,
              borderColor: theme.borderColor,
            }}
          >
            <Search size={16} className="text-neutral-400 mr-2 shrink-0" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="İndirilenlerde ara"
              className="w-full bg-transparent outline-none text-xs"
              style={{ color: theme.textPrimary }}
            />
          </div>
        </div>

        <div className="space-y-3">
          {filtered.length === 0 ? (
            <div
              className="p-12 text-center text-xs rounded-xl border"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor, color: theme.textSecondary }}
            >
              Henüz indirilmiş bir dosya yok.
            </div>
          ) : (
            filtered.map((item) => (
              <div
                key={item.id}
                className="p-4 rounded-xl border flex items-center justify-between gap-4 shadow-xs"
                style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div className="w-10 h-10 rounded-lg bg-blue-500/10 text-blue-500 flex items-center justify-center shrink-0">
                    <File size={22} />
                  </div>
                  <div className="min-w-0">
                    <div className="font-semibold text-xs truncate max-w-md" style={{ color: theme.textPrimary }}>
                      {item.filename}
                    </div>
                    <div className="text-[11px] text-neutral-400 truncate max-w-sm mt-0.5">
                      {item.size} · {item.timestamp}
                    </div>

                    {item.status === 'downloading' && (
                      <div className="w-48 bg-neutral-200 dark:bg-neutral-700 h-1.5 rounded-full overflow-hidden mt-2">
                        <div
                          className="bg-blue-500 h-full rounded-full transition-all duration-300"
                          style={{ width: `${item.progress}%` }}
                        />
                      </div>
                    )}
                  </div>
                </div>

                <div className="flex items-center gap-3 shrink-0">
                  {item.status === 'completed' ? (
                    <button
                      onClick={() => alert(`İndirilenler klasöründe gösterildi: ${item.filename}`)}
                      className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium border rounded-lg hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
                      style={{ borderColor: theme.borderColor }}
                    >
                      <Folder size={14} className="text-amber-500" />
                      <span>Klasörde Göster</span>
                    </button>
                  ) : (
                    <button
                      onClick={() => onToggleStatus(item.id)}
                      className="p-1.5 rounded-lg border hover:bg-black/5 dark:hover:bg-white/5"
                      style={{ borderColor: theme.borderColor }}
                    >
                      {item.status === 'downloading' ? <Pause size={14} /> : <Play size={14} />}
                    </button>
                  )}

                  <button
                    onClick={() => onRemoveDownload(item.id)}
                    title="Listeden sil"
                    className="p-1.5 rounded-lg hover:bg-red-500/10 text-neutral-400 hover:text-red-500 transition-colors"
                  >
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};
