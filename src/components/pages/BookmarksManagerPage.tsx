import React, { useState } from 'react';
import { Bookmark, BrowserTheme } from '../../types/browser';
import { Bookmark as BookmarkIcon, Search, Folder, Trash2, ExternalLink, Plus } from 'lucide-react';

interface BookmarksManagerPageProps {
  theme: BrowserTheme;
  bookmarks: Bookmark[];
  onNavigate: (url: string) => void;
  onDeleteBookmark: (id: string) => void;
  onAddBookmark: (title: string, url: string) => void;
}

export const BookmarksManagerPage: React.FC<BookmarksManagerPageProps> = ({
  theme,
  bookmarks,
  onNavigate,
  onDeleteBookmark,
  onAddBookmark,
}) => {
  const [search, setSearch] = useState('');
  const [showAddModal, setShowAddModal] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [newUrl, setNewUrl] = useState('');

  const filtered = bookmarks.filter(
    (b) =>
      b.title.toLowerCase().includes(search.toLowerCase()) ||
      b.url.toLowerCase().includes(search.toLowerCase())
  );

  const handleCreate = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newTitle.trim() || !newUrl.trim()) return;
    onAddBookmark(newTitle.trim(), newUrl.trim());
    setShowAddModal(false);
    setNewTitle('');
    setNewUrl('');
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
          <BookmarkIcon size={20} className="text-blue-500 fill-blue-500" />
          <h2 className="font-bold text-base">Yer İmleri</h2>
        </div>

        <div className="space-y-1">
          <button className="w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-semibold bg-blue-600/15 text-blue-600 dark:text-blue-400">
            <Folder size={15} />
            <span>Yer İmleri Çubuğu</span>
          </button>
          <button className="w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-semibold hover:bg-black/5 dark:hover:bg-white/5 opacity-80">
            <Folder size={15} />
            <span>Diğer Yer İmleri</span>
          </button>
          <button className="w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-semibold hover:bg-black/5 dark:hover:bg-white/5 opacity-80">
            <Folder size={15} />
            <span>Mobil Yer İmleri</span>
          </button>
        </div>
      </div>

      {/* Main Bookmarks content */}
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
              placeholder="Yer imlerinde ara"
              className="w-full bg-transparent outline-none text-xs"
              style={{ color: theme.textPrimary }}
            />
          </div>

          <button
            onClick={() => setShowAddModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold bg-blue-600 text-white rounded-lg hover:bg-blue-700 shadow-sm"
          >
            <Plus size={15} />
            <span>Yeni Yer İmi Ekle</span>
          </button>
        </div>

        {/* List of bookmarks */}
        <div
          className="rounded-xl border overflow-hidden shadow-xs divide-y divide-black/10 dark:divide-white/10"
          style={{
            backgroundColor: theme.toolbarBg,
            borderColor: theme.borderColor,
          }}
        >
          {filtered.length === 0 ? (
            <div className="p-12 text-center text-xs text-neutral-500">
              Kayıtlı yer imi bulunamadı.
            </div>
          ) : (
            filtered.map((item) => (
              <div
                key={item.id}
                className="flex items-center justify-between px-4 py-3 hover:bg-black/5 dark:hover:bg-white/5 transition-colors group"
              >
                <div className="flex items-center gap-3 min-w-0">
                  <span className="text-base shrink-0">{item.icon || '🌐'}</span>
                  <div className="min-w-0">
                    <button
                      onClick={() => onNavigate(item.url)}
                      className="text-xs font-semibold text-left truncate block max-w-md hover:underline hover:text-blue-500 transition-colors"
                      style={{ color: theme.textPrimary }}
                    >
                      {item.title}
                    </button>
                    <span className="text-[11px] text-neutral-400 truncate block max-w-md">
                      {item.url}
                    </span>
                  </div>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    onClick={() => onNavigate(item.url)}
                    title="Sekmede aç"
                    className="p-1.5 rounded hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400 hover:text-blue-500 transition-colors"
                  >
                    <ExternalLink size={15} />
                  </button>
                  <button
                    onClick={() => onDeleteBookmark(item.id)}
                    title="Sil"
                    className="p-1.5 rounded hover:bg-red-500/10 text-neutral-400 hover:text-red-500 transition-colors"
                  >
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      </div>

      {/* Add Modal */}
      {showAddModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-xs">
          <div
            className="w-full max-w-sm rounded-xl p-5 shadow-2xl border"
            style={{
              backgroundColor: theme.toolbarBg,
              borderColor: theme.borderColor,
              color: theme.textPrimary,
            }}
          >
            <h3 className="text-base font-semibold mb-4">Yer İmi Ekle</h3>
            <form onSubmit={handleCreate} className="space-y-4">
              <div>
                <label className="block text-xs font-medium mb-1" style={{ color: theme.textSecondary }}>
                  Başlık
                </label>
                <input
                  type="text"
                  required
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  placeholder="Başlık"
                  className="w-full text-xs px-3 py-2 rounded-lg border outline-none focus:border-blue-500"
                  style={{
                    backgroundColor: theme.omniboxBg,
                    borderColor: theme.borderColor,
                    color: theme.textPrimary,
                  }}
                />
              </div>

              <div>
                <label className="block text-xs font-medium mb-1" style={{ color: theme.textSecondary }}>
                  URL
                </label>
                <input
                  type="text"
                  required
                  value={newUrl}
                  onChange={(e) => setNewUrl(e.target.value)}
                  placeholder="https://..."
                  className="w-full text-xs px-3 py-2 rounded-lg border outline-none focus:border-blue-500"
                  style={{
                    backgroundColor: theme.omniboxBg,
                    borderColor: theme.borderColor,
                    color: theme.textPrimary,
                  }}
                />
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowAddModal(false)}
                  className="px-3 py-1.5 text-xs rounded-lg hover:bg-black/5 dark:hover:bg-white/10 font-medium"
                >
                  İptal
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 text-xs font-semibold text-white bg-blue-600 rounded-lg hover:bg-blue-700 shadow-sm"
                >
                  Kaydet
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
