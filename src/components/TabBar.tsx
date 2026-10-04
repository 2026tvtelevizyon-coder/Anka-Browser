import React, { useState } from 'react';
import { BrowserTheme, Tab } from '../types/browser';
import { AnkaLogo } from './AnkaLogo';
import {
  Plus,
  X,
  ChevronDown,
  Globe,
  Settings,
  Clock,
  Download,
  Bookmark as BookmarkIcon,
  Shield,
  Search,
} from 'lucide-react';

interface TabBarProps {
  tabs: Tab[];
  activeTabId: string;
  theme: BrowserTheme;
  onSelectTab: (id: string) => void;
  onCloseTab: (id: string, e: React.MouseEvent) => void;
  onNewTab: () => void;
}

export const TabBar: React.FC<TabBarProps> = ({
  tabs,
  activeTabId,
  theme,
  onSelectTab,
  onCloseTab,
  onNewTab,
}) => {
  const [showTabSearch, setShowTabSearch] = useState(false);
  const [tabSearchQuery, setTabSearchQuery] = useState('');

  const getTabIcon = (tab: Tab) => {
    if (tab.isLoading) {
      return (
        <div className="w-3.5 h-3.5 border-2 border-blue-500 border-t-transparent rounded-full animate-spin shrink-0" />
      );
    }
    if (tab.isIncognito) {
      return <Shield size={13} className="text-neutral-400 shrink-0" />;
    }
    if (tab.url.startsWith('anka://newtab')) {
      return <AnkaLogo size={14} className="shrink-0" />;
    }
    if (tab.url.startsWith('anka://settings')) {
      return <Settings size={13} className="text-neutral-400 shrink-0" />;
    }
    if (tab.url.startsWith('anka://history')) {
      return <Clock size={13} className="text-blue-500 shrink-0" />;
    }
    if (tab.url.startsWith('anka://downloads')) {
      return <Download size={13} className="text-emerald-500 shrink-0" />;
    }
    if (tab.url.startsWith('anka://bookmarks')) {
      return <BookmarkIcon size={13} className="text-amber-500 shrink-0" />;
    }
    if (tab.url.includes('google.com')) {
      return <span className="text-blue-500 font-bold text-xs shrink-0">G</span>;
    }
    if (tab.url.includes('youtube.com')) {
      return <span className="text-red-500 font-bold text-xs shrink-0">▶</span>;
    }
    if (tab.url.includes('github.com')) {
      return <span className="text-neutral-300 font-bold text-xs shrink-0">🐙</span>;
    }
    if (tab.url.includes('wikipedia.org')) {
      return <span className="font-serif font-bold text-xs shrink-0">W</span>;
    }
    return <Globe size={13} className="text-neutral-400 shrink-0" />;
  };

  const filteredTabs = tabs.filter((t) =>
    t.title.toLowerCase().includes(tabSearchQuery.toLowerCase()) ||
    t.url.toLowerCase().includes(tabSearchQuery.toLowerCase())
  );

  return (
    <div
      className="relative flex items-center justify-between w-full h-10 px-2 pt-1 select-none overflow-hidden"
      style={{
        backgroundColor: theme.tabStripBg,
        borderBottom: `1px solid ${theme.borderColor}`,
      }}
    >
      {/* Left side: Anka Logo Brand Mark */}
      <div className="flex items-center gap-2 pr-2 shrink-0">
        <div
          title="Anka Browser"
          className="cursor-pointer group flex items-center"
          onClick={onNewTab}
        >
          <AnkaLogo size={20} glow />
        </div>
      </div>

      {/* Tabs Container */}
      <div className="flex items-end flex-1 h-full min-w-0 overflow-x-auto no-scrollbar gap-1">
        {tabs.map((tab) => {
          const isActive = tab.id === activeTabId;

          return (
            <div
              key={tab.id}
              onClick={() => onSelectTab(tab.id)}
              className={`group relative flex items-center h-8.5 px-3 min-w-[120px] max-w-[220px] flex-1 text-xs cursor-pointer rounded-t-lg transition-all duration-150 ${
                isActive
                  ? 'shadow-sm z-10'
                  : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-85 hover:opacity-100'
              }`}
              style={{
                backgroundColor: isActive ? theme.tabActiveBg : 'transparent',
                color: isActive ? theme.tabActiveText : theme.tabInactiveText,
              }}
            >
              {/* Tab Icon */}
              <div className="mr-2 shrink-0">{getTabIcon(tab)}</div>

              {/* Tab Title */}
              <span className="truncate flex-1 text-[11.5px] font-medium">
                {tab.title || 'Yeni Sekme'}
              </span>

              {/* Close Button */}
              <button
                onClick={(e) => onCloseTab(tab.id, e)}
                title="Sekmeyi Kapat (Ctrl+W)"
                className={`ml-1.5 p-0.5 rounded-full hover:bg-black/15 dark:hover:bg-white/20 transition-opacity ${
                  isActive ? 'opacity-70 hover:opacity-100' : 'opacity-0 group-hover:opacity-70 hover:!opacity-100'
                }`}
              >
                <X size={12} />
              </button>

              {/* Inactive Tab Divider */}
              {!isActive && (
                <div
                  className="absolute right-0 top-2 bottom-2 w-[1px] opacity-25"
                  style={{ backgroundColor: theme.borderColor }}
                />
              )}
            </div>
          );
        })}

        {/* Plus / New Tab Button */}
        <button
          onClick={onNewTab}
          title="Yeni Sekme (Ctrl+T)"
          className="flex items-center justify-center w-7 h-7 mb-0.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors shrink-0"
          style={{ color: theme.tabInactiveText }}
        >
          <Plus size={16} />
        </button>
      </div>

      {/* Right controls: Tab search + Window Controls */}
      <div className="flex items-center h-full pl-2 shrink-0">
        {/* Tab Search Chevron */}
        <div className="relative">
          <button
            onClick={() => setShowTabSearch(!showTabSearch)}
            title="Sekmelerde Ara"
            className="flex items-center justify-center w-7 h-7 rounded-full hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
            style={{ color: theme.tabInactiveText }}
          >
            <ChevronDown size={14} />
          </button>

          {/* Tab Search Popover */}
          {showTabSearch && (
            <div
              className="absolute right-0 top-8 z-50 w-72 rounded-xl shadow-2xl border p-3 text-xs"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
                color: theme.textPrimary,
              }}
            >
              <div
                className="flex items-center gap-2 px-2.5 py-1.5 rounded-lg border mb-2"
                style={{
                  backgroundColor: theme.omniboxBg,
                  borderColor: theme.borderColor,
                }}
              >
                <Search size={14} className="text-neutral-400" />
                <input
                  type="text"
                  autoFocus
                  value={tabSearchQuery}
                  onChange={(e) => setTabSearchQuery(e.target.value)}
                  placeholder="Sekmelerde ara..."
                  className="w-full bg-transparent outline-none text-xs"
                />
              </div>

              <div className="max-h-48 overflow-y-auto space-y-1">
                {filteredTabs.map((t) => (
                  <button
                    key={t.id}
                    onClick={() => {
                      onSelectTab(t.id);
                      setShowTabSearch(false);
                    }}
                    className="w-full flex items-center justify-between p-2 rounded-lg hover:bg-black/5 dark:hover:bg-white/5 text-left"
                  >
                    <div className="flex items-center gap-2 truncate">
                      {getTabIcon(t)}
                      <span className="truncate font-medium">{t.title}</span>
                    </div>
                    {t.id === activeTabId && (
                      <span className="text-[10px] text-blue-500 font-bold shrink-0">Aktif</span>
                    )}
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
