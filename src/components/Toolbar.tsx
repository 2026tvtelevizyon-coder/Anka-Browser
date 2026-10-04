import React, { useState, useRef, useEffect } from 'react';
import { BrowserTheme, ExtensionItem, Tab } from '../types/browser';
import {
  ArrowLeft,
  ArrowRight,
  RotateCw,
  X,
  Home,
  Lock,
  Star,
  MoreVertical,
  Moon,
  Sun,
  Search,
  ExternalLink,
  ZoomIn,
  ZoomOut,
  Maximize2,
  Settings,
  Clock,
  Download,
  Bookmark as BookmarkIcon,
  Terminal,
  Share2,
  Languages,
  Puzzle,
  User,
  Check,
} from 'lucide-react';
import { SiteInfoModal } from './SiteInfoModal';
import { BookmarkStarPopover } from './BookmarkStarPopover';

interface ToolbarProps {
  currentTab: Tab;
  theme: BrowserTheme;
  isBookmarked: boolean;
  zoomLevel: number;
  extensions: ExtensionItem[];
  onToggleExtension: (id: string) => void;
  onNavigate: (url: string) => void;
  onBack: () => void;
  onForward: () => void;
  onReload: () => void;
  onHome: () => void;
  onSaveBookmark: (title: string, url: string) => void;
  onRemoveBookmark: (url: string) => void;
  onZoomChange: (delta: number) => void;
  onResetZoom: () => void;
  onToggleDevTools: () => void;
  onOpenFindInPage: () => void;
  onToggleIncognito: () => void;
  onToggleDarkMode: () => void;
}

export const Toolbar: React.FC<ToolbarProps> = ({
  currentTab,
  theme,
  isBookmarked,
  zoomLevel,
  extensions,
  onToggleExtension,
  onNavigate,
  onBack,
  onForward,
  onReload,
  onHome,
  onSaveBookmark,
  onRemoveBookmark,
  onZoomChange,
  onResetZoom,
  onToggleDevTools,
  onOpenFindInPage,
  onToggleIncognito,
  onToggleDarkMode,
}) => {
  const [inputUrl, setInputUrl] = useState(currentTab.url);
  const [isFocused, setIsFocused] = useState(false);
  const [showMenu, setShowMenu] = useState(false);
  const [showProfileMenu, setShowProfileMenu] = useState(false);
  const [showExtensionsMenu, setShowExtensionsMenu] = useState(false);
  const [showSiteInfo, setShowSiteInfo] = useState(false);
  const [showBookmarkDialog, setShowBookmarkDialog] = useState(false);

  const inputRef = useRef<HTMLInputElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setInputUrl(currentTab.url);
  }, [currentTab.url]);

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter') {
      const val = inputUrl.trim();
      if (!val) return;
      if (val.startsWith('http://') || val.startsWith('https://') || val.startsWith('anka://')) {
        onNavigate(val);
      } else if (val.includes('.') && !val.includes(' ')) {
        onNavigate(`https://${val}`);
      } else {
        onNavigate(`https://www.google.com/search?q=${encodeURIComponent(val)}`);
      }
      setIsFocused(false);
      inputRef.current?.blur();
    } else if (e.key === 'Escape') {
      setInputUrl(currentTab.url);
      setIsFocused(false);
      inputRef.current?.blur();
    }
  };

  const canGoBack = currentTab.historyIndex > 0;
  const canGoForward = currentTab.historyIndex < currentTab.history.length - 1;

  // Search Suggestions for Omnibox dropdown
  const suggestions = [
    { label: `${inputUrl} - Google'da Ara`, url: `https://www.google.com/search?q=${encodeURIComponent(inputUrl)}`, icon: '🔍' },
    { label: 'Uzantılar (anka://extensions)', url: 'anka://extensions', icon: '🧩' },
    { label: 'Ayarlar (anka://settings)', url: 'anka://settings', icon: '⚙️' },
    { label: 'Geçmiş (anka://history)', url: 'anka://history', icon: '🕒' },
    { label: 'İndirilenler (anka://downloads)', url: 'anka://downloads', icon: '⬇️' },
    { label: 'Yer İmleri (anka://bookmarks)', url: 'anka://bookmarks', icon: '⭐' },
    { label: 'Vikipedi - Özgür Ansiklopedi', url: 'https://tr.wikipedia.org', icon: '📚' },
  ].filter((s) => !inputUrl || s.label.toLowerCase().includes(inputUrl.toLowerCase()) || s.url.toLowerCase().includes(inputUrl.toLowerCase()));

  return (
    <div
      className="relative flex items-center h-11 px-3 gap-2 border-b select-none z-20"
      style={{
        backgroundColor: theme.toolbarBg,
        borderColor: theme.borderColor,
      }}
    >
      {/* Navigation Buttons: Back, Forward, Reload, Home */}
      <div className="flex items-center gap-0.5 shrink-0">
        <button
          onClick={onBack}
          disabled={!canGoBack}
          title="Geri dönmek için tıklayın"
          className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
          style={{ color: theme.textPrimary }}
        >
          <ArrowLeft size={16} />
        </button>

        <button
          onClick={onForward}
          disabled={!canGoForward}
          title="İleri gitmek için tıklayın"
          className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
          style={{ color: theme.textPrimary }}
        >
          <ArrowRight size={16} />
        </button>

        <button
          onClick={onReload}
          title={currentTab.isLoading ? 'Yüklemeyi durdur' : 'Bu sayfayı yeniden yükle'}
          className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
          style={{ color: theme.textPrimary }}
        >
          {currentTab.isLoading ? (
            <X size={16} />
          ) : (
            <RotateCw size={15} />
          )}
        </button>

        <button
          onClick={onHome}
          title="Ana Sayfayı Aç (Yeni Sekme)"
          className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
          style={{ color: theme.textPrimary }}
        >
          <Home size={16} />
        </button>
      </div>

      {/* Omnibox / Address Bar */}
      <div className="relative flex-1 max-w-4xl mx-2">
        <div
          className={`flex items-center h-8 px-3 rounded-full border transition-all duration-150 ${
            isFocused ? 'ring-2 ring-blue-500/40 border-blue-500' : ''
          }`}
          style={{
            backgroundColor: theme.omniboxBg,
            borderColor: isFocused ? '#1A73E8' : theme.omniboxBorder,
          }}
        >
          {/* Security / Lock Icon */}
          <button
            onClick={() => setShowSiteInfo(!showSiteInfo)}
            title="Site bilgilerini görüntüle"
            className="p-1 rounded-full hover:bg-black/10 dark:hover:bg-white/10 mr-1.5 text-neutral-500 dark:text-neutral-400 shrink-0"
          >
            <Lock size={13} className="text-emerald-500" />
          </button>

          {/* URL Input */}
          <input
            ref={inputRef}
            type="text"
            value={inputUrl}
            onChange={(e) => setInputUrl(e.target.value)}
            onFocus={() => {
              setIsFocused(true);
              inputRef.current?.select();
            }}
            onBlur={() => setTimeout(() => setIsFocused(false), 200)}
            onKeyDown={handleKeyDown}
            placeholder="Arama yapın veya bir web adresi yazın"
            className="w-full bg-transparent outline-none text-xs font-normal"
            style={{ color: theme.textPrimary }}
          />

          {/* Right Action Icons in Omnibox */}
          <div className="flex items-center gap-1 shrink-0 ml-2">
            {/* Zoom indicator button if changed */}
            {zoomLevel !== 100 && (
              <button
                onClick={onResetZoom}
                title="Yakınlaştırmayı sıfırla"
                className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-blue-500/10 text-blue-500 font-semibold"
              >
                %{zoomLevel}
              </button>
            )}

            {/* Translate icon */}
            <button
              title="Bu sayfayı çevir"
              onClick={() => alert("Google Çeviri: Sayfa Türkçeye çevrildi.")}
              className="p-1 rounded-full hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400 hover:text-neutral-200"
            >
              <Languages size={14} />
            </button>

            {/* Bookmark star icon */}
            <button
              onClick={() => setShowBookmarkDialog(!showBookmarkDialog)}
              title={isBookmarked ? 'Bu sekmeyi yer işaretlerinden kaldır' : 'Bu sekmeyi yer işaretlerine ekle'}
              className="p-1 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
            >
              <Star
                size={14}
                className={
                  isBookmarked
                    ? 'text-blue-500 fill-blue-500'
                    : 'text-neutral-400 hover:text-neutral-200'
                }
              />
            </button>
          </div>
        </div>

        {/* Omnibox Autocomplete Dropdown */}
        {isFocused && suggestions.length > 0 && (
          <div
            className="absolute top-9 left-0 right-0 z-50 rounded-2xl shadow-2xl border p-2 mt-1"
            style={{
              backgroundColor: theme.toolbarBg,
              borderColor: theme.borderColor,
            }}
          >
            {suggestions.map((item, idx) => (
              <div
                key={idx}
                onMouseDown={() => {
                  onNavigate(item.url);
                  setIsFocused(false);
                }}
                className="flex items-center justify-between px-3 py-2 rounded-xl text-xs cursor-pointer hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2.5 truncate">
                  <span className="text-sm shrink-0">{item.icon}</span>
                  <span className="font-medium truncate" style={{ color: theme.textPrimary }}>
                    {item.label}
                  </span>
                </div>
                <span className="text-[10px] text-neutral-400 font-mono shrink-0 ml-2">
                  {item.url}
                </span>
              </div>
            ))}
          </div>
        )}

        {/* Site Security Info Popover */}
        {showSiteInfo && (
          <SiteInfoModal
            url={currentTab.url}
            theme={theme}
            onClose={() => setShowSiteInfo(false)}
          />
        )}

        {/* Bookmark Star Popover */}
        {showBookmarkDialog && (
          <BookmarkStarPopover
            currentUrl={currentTab.url}
            currentTitle={currentTab.title}
            theme={theme}
            isBookmarked={isBookmarked}
            onSaveBookmark={onSaveBookmark}
            onRemoveBookmark={onRemoveBookmark}
            onClose={() => setShowBookmarkDialog(false)}
          />
        )}
      </div>

      {/* Extensions & Right Actions */}
      <div className="flex items-center gap-1 shrink-0">
        {/* Chrome Extensions Button (Puzzle Icon) */}
        <div className="relative">
          <button
            onClick={() => setShowExtensionsMenu(!showExtensionsMenu)}
            title="Uzantılar"
            className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
            style={{ color: theme.textPrimary }}
          >
            <Puzzle size={16} />
          </button>

          {/* Chrome Extensions Dropdown Menu */}
          {showExtensionsMenu && (
            <div
              className="absolute right-0 top-10 z-50 w-72 rounded-xl shadow-2xl border p-3 text-xs select-none"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
                color: theme.textPrimary,
              }}
            >
              <div className="flex items-center justify-between pb-2.5 mb-2 border-b" style={{ borderColor: theme.borderColor }}>
                <span className="font-bold text-xs">Uzantılar</span>
                <button
                  onClick={() => {
                    onNavigate('https://chromewebstore.google.com');
                    setShowExtensionsMenu(false);
                  }}
                  className="text-[11px] text-blue-500 hover:underline flex items-center gap-1 font-medium"
                >
                  <ExternalLink size={12} />
                  <span>Mağaza</span>
                </button>
              </div>

              <div className="space-y-1 max-h-60 overflow-y-auto">
                {extensions.map((ext) => (
                  <div
                    key={ext.id}
                    className="flex items-center justify-between p-2 rounded-lg hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
                  >
                    <div className="flex items-center gap-2.5 min-w-0">
                      <span className="text-base shrink-0">{ext.icon}</span>
                      <div className="min-w-0">
                        <div className="font-semibold text-xs truncate max-w-[150px]">{ext.name}</div>
                        <div className="text-[10px] text-neutral-400">v{ext.version}</div>
                      </div>
                    </div>

                    <button
                      onClick={() => onToggleExtension(ext.id)}
                      className={`w-7 h-4 rounded-full p-0.5 transition-colors ${
                        ext.enabled ? 'bg-blue-600' : 'bg-neutral-300 dark:bg-neutral-700'
                      }`}
                    >
                      <div
                        className={`w-3 h-3 rounded-full bg-white transition-transform ${
                          ext.enabled ? 'translate-x-3' : 'translate-x-0'
                        }`}
                      />
                    </button>
                  </div>
                ))}
              </div>

              <div className="pt-2.5 mt-2 border-t" style={{ borderColor: theme.borderColor }}>
                <button
                  onClick={() => {
                    onNavigate('anka://extensions');
                    setShowExtensionsMenu(false);
                  }}
                  className="w-full text-center py-1.5 text-xs font-semibold text-blue-500 hover:bg-blue-500/10 rounded-lg transition-colors"
                >
                  Uzantıları Yönet
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Quick Dark/Light Mode toggle */}
        <button
          onClick={onToggleDarkMode}
          title={theme.isDark ? 'Açık Temaya Geç' : 'Koyu Temaya Geç'}
          className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
          style={{ color: theme.textPrimary }}
        >
          {theme.isDark ? <Sun size={16} /> : <Moon size={16} />}
        </button>

        {/* Generic Chrome User Profile */}
        <div className="relative">
          <button
            onClick={() => setShowProfileMenu(!showProfileMenu)}
            title="Profil 1"
            className="w-7 h-7 rounded-full bg-neutral-200 dark:bg-neutral-700 text-neutral-600 dark:text-neutral-300 flex items-center justify-center hover:opacity-90 shadow-xs"
          >
            <User size={15} />
          </button>

          {showProfileMenu && (
            <div
              className="absolute right-0 top-10 z-50 w-64 rounded-xl shadow-2xl border p-4 text-xs select-none"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
                color: theme.textPrimary,
              }}
            >
              <div className="flex items-center gap-3 pb-3 border-b" style={{ borderColor: theme.borderColor }}>
                <div className="w-10 h-10 rounded-full bg-neutral-200 dark:bg-neutral-700 text-neutral-600 dark:text-neutral-300 flex items-center justify-center">
                  <User size={20} />
                </div>
                <div>
                  <div className="font-bold text-xs">Profil 1</div>
                  <div className="text-[10px] text-emerald-500 font-semibold mt-0.5">● Senkronizasyon açık</div>
                </div>
              </div>
              <div className="pt-2 space-y-1">
                <button
                  onClick={() => {
                    onNavigate('anka://settings');
                    setShowProfileMenu(false);
                  }}
                  className="w-full text-left px-2.5 py-1.5 rounded hover:bg-black/5 dark:hover:bg-white/10 text-xs font-medium"
                >
                  Profili Özelleştir
                </button>
                <button
                  onClick={() => {
                    onToggleIncognito();
                    setShowProfileMenu(false);
                  }}
                  className="w-full text-left px-2.5 py-1.5 rounded hover:bg-black/5 dark:hover:bg-white/10 text-xs font-medium text-neutral-400 hover:text-white"
                >
                  Misafir Modunu Aç
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Chrome 3-dot kebab menu button */}
        <div className="relative" ref={menuRef}>
          <button
            onClick={() => setShowMenu(!showMenu)}
            title="Anka'yı özelleştirin ve kontrol edin"
            className="p-1.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
            style={{ color: theme.textPrimary }}
          >
            <MoreVertical size={16} />
          </button>

          {/* Full Chrome-style Dropdown Menu */}
          {showMenu && (
            <div
              className="absolute right-0 top-10 z-50 w-64 rounded-xl shadow-2xl border py-1.5 text-xs select-none"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
                color: theme.textPrimary,
              }}
            >
              <button
                onClick={() => {
                  onNavigate('anka://newtab');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <span>Yeni Sekme</span>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+T</span>
              </button>

              <button
                onClick={() => {
                  onToggleIncognito();
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <span>Yeni Gizli Pencere</span>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+Shift+N</span>
              </button>

              <div className="my-1 border-t" style={{ borderColor: theme.borderColor }} />

              <button
                onClick={() => {
                  onNavigate('anka://history');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <Clock size={14} className="text-neutral-400" />
                  <span>Geçmiş</span>
                </div>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+H</span>
              </button>

              <button
                onClick={() => {
                  onNavigate('anka://downloads');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <Download size={14} className="text-neutral-400" />
                  <span>İndirilenler</span>
                </div>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+J</span>
              </button>

              <button
                onClick={() => {
                  onNavigate('anka://bookmarks');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <BookmarkIcon size={14} className="text-neutral-400" />
                  <span>Yer İmleri</span>
                </div>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+Shift+O</span>
              </button>

              <button
                onClick={() => {
                  onNavigate('anka://extensions');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <Puzzle size={14} className="text-neutral-400" />
                  <span>Uzantılar</span>
                </div>
              </button>

              <div className="my-1 border-t" style={{ borderColor: theme.borderColor }} />

              {/* Zoom Controls */}
              <div className="flex items-center justify-between px-4 py-2">
                <span>Yakınlaştır</span>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => onZoomChange(-10)}
                    className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 font-bold"
                  >
                    -
                  </button>
                  <span className="font-mono text-[11px] w-9 text-center tabular-nums">
                    %{zoomLevel}
                  </span>
                  <button
                    onClick={() => onZoomChange(10)}
                    className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 font-bold"
                  >
                    +
                  </button>
                </div>
              </div>

              <button
                onClick={() => {
                  onOpenFindInPage();
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <span>Sayfada Bul...</span>
                <span className="text-[10px] text-neutral-400 font-mono">Ctrl+F</span>
              </button>

              <div className="my-1 border-t" style={{ borderColor: theme.borderColor }} />

              <button
                onClick={() => {
                  onNavigate('anka://settings');
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <Settings size={14} className="text-neutral-400" />
                  <span>Ayarlar</span>
                </div>
              </button>

              <button
                onClick={() => {
                  onToggleDevTools();
                  setShowMenu(false);
                }}
                className="w-full flex items-center justify-between px-4 py-2 hover:bg-black/5 dark:hover:bg-white/10"
              >
                <div className="flex items-center gap-2">
                  <Terminal size={14} className="text-blue-500" />
                  <span>Geliştirici Araçları</span>
                </div>
                <span className="text-[10px] text-neutral-400 font-mono">F12</span>
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
