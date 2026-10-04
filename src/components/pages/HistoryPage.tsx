import React, { useState } from 'react';
import { BrowserTheme, HistoryItem } from '../../types/browser';
import { Search, Trash2, Clock, Globe, MoreVertical, CheckSquare, Square } from 'lucide-react';

interface HistoryPageProps {
  theme: BrowserTheme;
  history: HistoryItem[];
  onNavigate: (url: string) => void;
  onDeleteItem: (id: string) => void;
  onClearAll: () => void;
}

export const HistoryPage: React.FC<HistoryPageProps> = ({
  theme,
  history,
  onNavigate,
  onDeleteItem,
  onClearAll,
}) => {
  const [search, setSearch] = useState('');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);

  const filteredHistory = history.filter(
    (item) =>
      item.title.toLowerCase().includes(search.toLowerCase()) ||
      item.url.toLowerCase().includes(search.toLowerCase())
  );

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  const deleteSelected = () => {
    selectedIds.forEach((id) => onDeleteItem(id));
    setSelectedIds([]);
  };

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
          <Clock size={20} className="text-blue-500" />
          <h2 className="font-bold text-base">Geçmiş</h2>
        </div>

        <div className="space-y-1">
          <button className="w-full text-left px-3 py-2 rounded-lg text-xs font-semibold bg-blue-600/15 text-blue-600 dark:text-blue-400">
            Chrome / Anka Geçmişi
          </button>
          <button
            onClick={onClearAll}
            className="w-full flex items-center gap-2 px-3 py-2 rounded-lg text-xs font-semibold text-red-600 hover:bg-red-500/10 transition-colors"
          >
            <Trash2 size={15} />
            <span>Tarama Verilerini Temizle</span>
          </button>
        </div>
      </div>

      {/* Main History timeline */}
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
              placeholder="Geçmişte ara"
              className="w-full bg-transparent outline-none text-xs"
              style={{ color: theme.textPrimary }}
            />
          </div>

          {selectedIds.length > 0 && (
            <button
              onClick={deleteSelected}
              className="px-3 py-1.5 text-xs font-semibold bg-red-600 text-white rounded-lg hover:bg-red-700 shadow-sm flex items-center gap-1.5"
            >
              <Trash2 size={13} />
              <span>Seçilenleri Sil ({selectedIds.length})</span>
            </button>
          )}
        </div>

        {/* History items card */}
        <div
          className="rounded-xl border overflow-hidden shadow-xs"
          style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
        >
          {filteredHistory.length === 0 ? (
            <div className="p-12 text-center text-xs text-neutral-500">
              Gösterilecek geçmiş kaydı bulunamadı.
            </div>
          ) : (
            <div className="divide-y divide-black/10 dark:divide-white/10">
              {filteredHistory.map((item) => {
                const isSelected = selectedIds.includes(item.id);
                return (
                  <div
                    key={item.id}
                    className="flex items-center justify-between px-4 py-3 hover:bg-black/5 dark:hover:bg-white/5 transition-colors group"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <button
                        onClick={() => toggleSelect(item.id)}
                        className="text-neutral-400 hover:text-neutral-600 cursor-pointer"
                      >
                        {isSelected ? (
                          <CheckSquare size={16} className="text-blue-500" />
                        ) : (
                          <Square size={16} />
                        )}
                      </button>

                      <span className="text-xs text-neutral-400 font-mono tabular-nums shrink-0">
                        {item.timeStr}
                      </span>

                      <Globe size={16} className="text-neutral-400 shrink-0" />

                      <div className="min-w-0">
                        <button
                          onClick={() => onNavigate(item.url)}
                          className="text-xs font-medium text-left truncate block max-w-lg hover:underline hover:text-blue-500 transition-colors"
                          style={{ color: theme.textPrimary }}
                        >
                          {item.title}
                        </button>
                        <span className="text-[11px] text-neutral-400 truncate block max-w-md">
                          {item.url}
                        </span>
                      </div>
                    </div>

                    <button
                      onClick={() => onDeleteItem(item.id)}
                      title="Geçmişten kaldır"
                      className="opacity-0 group-hover:opacity-100 p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400 hover:text-red-500 transition-all"
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
