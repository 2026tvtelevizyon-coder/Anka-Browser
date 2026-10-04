import React, { useState } from 'react';
import { AnkaLogo } from '../AnkaLogo';
import { QUICK_SHORTCUTS } from '../../data/initialData';
import { Search, Mic, Camera, Plus, Palette } from 'lucide-react';
import { BrowserTheme, ShortcutItem } from '../../types/browser';

interface NewTabPageProps {
  onNavigate: (url: string) => void;
  onOpenCustomize: () => void;
  theme: BrowserTheme;
  shortcuts: ShortcutItem[];
  onAddShortcut: (name: string, url: string) => void;
}

export const NewTabPage: React.FC<NewTabPageProps> = ({
  onNavigate,
  onOpenCustomize,
  theme,
  shortcuts,
  onAddShortcut,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [showAddModal, setShowAddModal] = useState(false);
  const [newShortcutName, setNewShortcutName] = useState('');
  const [newShortcutUrl, setNewShortcutUrl] = useState('');

  const handleSearch = (e: React.FormEvent) => {
    e.preventDefault();
    if (!searchQuery.trim()) return;
    if (searchQuery.startsWith('http://') || searchQuery.startsWith('https://') || searchQuery.includes('.')) {
      onNavigate(searchQuery.startsWith('http') ? searchQuery : `https://${searchQuery}`);
    } else {
      onNavigate(`https://www.google.com/search?q=${encodeURIComponent(searchQuery)}`);
    }
  };

  const handleCreateShortcut = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newShortcutName.trim() || !newShortcutUrl.trim()) return;
    onAddShortcut(newShortcutName.trim(), newShortcutUrl.trim());
    setShowAddModal(false);
    setNewShortcutName('');
    setNewShortcutUrl('');
  };

  return (
    <div
      className="relative flex flex-col items-center justify-between min-h-full w-full px-4 py-8 overflow-y-auto"
      style={{
        backgroundColor: theme.pageBg,
        color: theme.textPrimary,
      }}
    >
      {/* Top right quick widgets */}
      <div className="w-full flex items-center justify-end max-w-5xl mb-6">
        <div className="flex items-center gap-4 text-xs font-medium">
          <button
            onClick={() => onNavigate('https://mail.google.com')}
            className="hover:underline transition-opacity"
          >
            Gmail
          </button>
          <button
            onClick={() => onNavigate('https://images.google.com')}
            className="hover:underline transition-opacity"
          >
            Görseller
          </button>
          <button
            onClick={() => onNavigate('anka://settings')}
            className="hover:underline transition-opacity"
          >
            Ayarlar
          </button>
        </div>
      </div>

      {/* Main Center Area */}
      <div className="flex flex-col items-center justify-center w-full max-w-2xl my-auto">
        {/* Anka Logo & Title */}
        <div className="flex flex-col items-center mb-8 select-none">
          <div className="relative group cursor-pointer" onClick={() => onNavigate('anka://newtab')}>
            <AnkaLogo size={88} glow className="transition-transform transform duration-300 group-hover:scale-105" />
          </div>
          <h1 className="mt-4 text-4xl font-extrabold tracking-tight flex items-center gap-2 font-display">
            <span>Anka</span>
            <span className="font-light text-rose-500">Browser</span>
          </h1>
          <p className="text-xs text-neutral-500 dark:text-neutral-400 mt-1 font-medium">
            Hızlı, Güvenli ve Özgür İnternet Deneyimi
          </p>
        </div>

        {/* Omnibox / Search Box */}
        <form
          onSubmit={handleSearch}
          className="w-full relative flex items-center rounded-full shadow-lg border border-black/10 dark:border-white/15 px-4 py-3.5 transition-all duration-200 focus-within:shadow-xl focus-within:border-blue-500"
          style={{ backgroundColor: theme.omniboxBg }}
        >
          <Search size={20} className="text-neutral-400 mr-3 shrink-0" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Google'da arayın veya bir web adresi yazın"
            className="w-full bg-transparent outline-none text-sm font-normal placeholder:text-neutral-400"
            style={{ color: theme.textPrimary }}
          />

          <div className="flex items-center gap-2 ml-2">
            <button
              type="button"
              title="Sesle ara"
              onClick={() => alert("Sesli arama özelliği mikrofon erişimiyle çalışır.")}
              className="p-1.5 rounded-full hover:bg-black/5 dark:hover:bg-white/10 text-neutral-400 hover:text-neutral-200 transition-colors"
            >
              <Mic size={18} />
            </button>
            <button
              type="button"
              title="Görselle ara (Google Lens)"
              onClick={() => alert("Görsel arama modülü.")}
              className="p-1.5 rounded-full hover:bg-black/5 dark:hover:bg-white/10 text-neutral-400 hover:text-neutral-200 transition-colors"
            >
              <Camera size={18} />
            </button>
          </div>
        </form>

        {/* Shortcut Tiles Grid */}
        <div className="grid grid-cols-4 sm:grid-cols-5 gap-y-6 gap-x-4 mt-10 w-full max-w-xl">
          {shortcuts.map((sc, idx) => (
            <button
              key={idx}
              onClick={() => onNavigate(sc.url)}
              className="group flex flex-col items-center focus:outline-none"
            >
              <div
                className="w-12 h-12 rounded-full flex items-center justify-center font-bold text-sm shadow-sm transition-all duration-200 group-hover:scale-110 group-hover:shadow-md"
                style={{ backgroundColor: sc.bg, color: '#FFFFFF' }}
              >
                {sc.char}
              </div>
              <span
                className="mt-2 text-xs truncate max-w-[76px] font-medium transition-colors group-hover:underline"
                style={{ color: theme.textPrimary }}
              >
                {sc.name}
              </span>
            </button>
          ))}

          {/* Add Shortcut Tile */}
          <button
            onClick={() => setShowAddModal(true)}
            className="group flex flex-col items-center focus:outline-none"
          >
            <div
              className="w-12 h-12 rounded-full flex items-center justify-center border border-dashed border-neutral-400 dark:border-neutral-600 transition-all duration-200 group-hover:scale-110 group-hover:border-blue-500 hover:bg-black/5 dark:hover:bg-white/5"
              style={{ color: theme.textSecondary }}
            >
              <Plus size={20} />
            </div>
            <span
              className="mt-2 text-xs truncate max-w-[76px] font-medium transition-colors"
              style={{ color: theme.textSecondary }}
            >
              Kısayol ekle
            </span>
          </button>
        </div>
      </div>

      {/* Bottom Bar: Customize button */}
      <div className="w-full flex items-center justify-end max-w-5xl mt-6">
        <button
          onClick={onOpenCustomize}
          className="flex items-center gap-2 px-3.5 py-2 text-xs font-semibold rounded-full border border-black/15 dark:border-white/20 hover:bg-black/5 dark:hover:bg-white/10 transition-colors shadow-sm"
          style={{ backgroundColor: theme.toolbarBg, color: theme.textPrimary }}
        >
          <Palette size={15} />
          <span>Anka'yı Özelleştirin</span>
        </button>
      </div>

      {/* Add Shortcut Modal */}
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
            <h3 className="text-base font-semibold mb-4">Kısayol Ekle</h3>
            <form onSubmit={handleCreateShortcut} className="space-y-4">
              <div>
                <label className="block text-xs font-medium mb-1" style={{ color: theme.textSecondary }}>
                  Ad
                </label>
                <input
                  type="text"
                  required
                  value={newShortcutName}
                  onChange={(e) => setNewShortcutName(e.target.value)}
                  placeholder="örn. Wikipedia"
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
                  value={newShortcutUrl}
                  onChange={(e) => setNewShortcutUrl(e.target.value)}
                  placeholder="örn. https://wikipedia.org"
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
                  Bitti
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
