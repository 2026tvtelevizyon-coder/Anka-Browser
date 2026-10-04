import React, { useState } from 'react';
import { Bookmark, BrowserTheme } from '../types/browser';
import { Folder, MoreHorizontal, ChevronRight, Plus } from 'lucide-react';

interface BookmarksBarProps {
  bookmarks: Bookmark[];
  theme: BrowserTheme;
  onNavigate: (url: string) => void;
  onOpenBookmarksManager: () => void;
  onAddBookmark: (title: string, url: string) => void;
}

export const BookmarksBar: React.FC<BookmarksBarProps> = ({
  bookmarks,
  theme,
  onNavigate,
  onOpenBookmarksManager,
  onAddBookmark,
}) => {
  const [showAllBookmarksMenu, setShowAllBookmarksMenu] = useState(false);

  return (
    <div
      className="relative flex items-center h-7 px-3 border-b text-[11px] select-none z-10 overflow-hidden"
      style={{
        backgroundColor: theme.toolbarBg,
        borderColor: theme.borderColor,
      }}
    >
      {/* Bookmarks List */}
      <div className="flex items-center gap-1 flex-1 overflow-x-auto no-scrollbar">
        {bookmarks.slice(0, 10).map((bm) => (
          <button
            key={bm.id}
            onClick={() => onNavigate(bm.url)}
            title={bm.url}
            className="flex items-center gap-1.5 px-2 py-0.5 rounded hover:bg-black/10 dark:hover:bg-white/10 transition-colors whitespace-nowrap shrink-0 max-w-[140px]"
            style={{ color: theme.textPrimary }}
          >
            <span className="text-xs">{bm.icon || '🌐'}</span>
            <span className="truncate">{bm.title}</span>
          </button>
        ))}

        <button
          onClick={() => {
            const title = prompt('Yer imi adı:', 'Yeni Bağlantı');
            const url = prompt('URL:', 'https://');
            if (title && url) onAddBookmark(title, url);
          }}
          title="Yeni yer imi ekle"
          className="flex items-center gap-1 px-1.5 py-0.5 rounded text-neutral-400 hover:text-neutral-200 hover:bg-black/10 dark:hover:bg-white/10 shrink-0"
        >
          <Plus size={12} />
        </button>
      </div>

      {/* "Tüm Yer İmleri" / All Bookmarks folder on right */}
      <div className="relative shrink-0 pl-2">
        <button
          onClick={() => setShowAllBookmarksMenu(!showAllBookmarksMenu)}
          className="flex items-center gap-1 px-2 py-0.5 rounded hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
          style={{ color: theme.textPrimary }}
        >
          <Folder size={12} className="text-amber-500 fill-amber-500/20" />
          <span className="font-medium">Tüm Yer İmleri</span>
        </button>

        {showAllBookmarksMenu && (
          <div
            className="absolute right-0 top-7 z-50 w-56 rounded-xl shadow-2xl border p-1 text-xs"
            style={{
              backgroundColor: theme.toolbarBg,
              borderColor: theme.borderColor,
              color: theme.textPrimary,
            }}
          >
            <div className="max-h-60 overflow-y-auto space-y-0.5">
              {bookmarks.map((b) => (
                <button
                  key={b.id}
                  onClick={() => {
                    onNavigate(b.url);
                    setShowAllBookmarksMenu(false);
                  }}
                  className="w-full flex items-center gap-2 px-2.5 py-1.5 rounded-lg hover:bg-black/5 dark:hover:bg-white/10 text-left truncate"
                >
                  <span className="shrink-0">{b.icon || '🌐'}</span>
                  <span className="truncate">{b.title}</span>
                </button>
              ))}
            </div>

            <div className="border-t my-1" style={{ borderColor: theme.borderColor }} />

            <button
              onClick={() => {
                onOpenBookmarksManager();
                setShowAllBookmarksMenu(false);
              }}
              className="w-full text-left px-2.5 py-1.5 rounded-lg hover:bg-black/5 dark:hover:bg-white/10 text-blue-500 font-semibold"
            >
              Yer İmi Yöneticisini Aç
            </button>
          </div>
        )}
      </div>
    </div>
  );
};
