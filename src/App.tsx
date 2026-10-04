/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useState, useEffect, useCallback } from 'react';
import {
  INITIAL_BOOKMARKS,
  INITIAL_DOWNLOADS,
  INITIAL_EXTENSIONS,
  INITIAL_HISTORY,
  INITIAL_TABS,
  INITIAL_THEMES,
  QUICK_SHORTCUTS,
} from './data/initialData';
import { Bookmark, BrowserTheme, DownloadItem, ExtensionItem, HistoryItem, ShortcutItem, Tab } from './types/browser';
import { TabBar } from './components/TabBar';
import { Toolbar } from './components/Toolbar';
import { BookmarksBar } from './components/BookmarksBar';
import { NewTabPage } from './components/pages/NewTabPage';
import { SettingsPage } from './components/pages/SettingsPage';
import { HistoryPage } from './components/pages/HistoryPage';
import { DownloadsPage } from './components/pages/DownloadsPage';
import { BookmarksManagerPage } from './components/pages/BookmarksManagerPage';
import { ExtensionsPage } from './components/pages/ExtensionsPage';
import { WebPageView } from './components/pages/WebPageView';
import { DevTools } from './components/DevTools';
import { CustomizeModal } from './components/CustomizeModal';
import { FindInPage } from './components/FindInPage';

export default function App() {
  const [tabs, setTabs] = useState<Tab[]>(INITIAL_TABS);
  const [activeTabId, setActiveTabId] = useState<string>('tab-1');
  const [theme, setTheme] = useState<BrowserTheme>(INITIAL_THEMES[0]); // Chrome Klasik Açık
  const [bookmarks, setBookmarks] = useState<Bookmark[]>(INITIAL_BOOKMARKS);
  const [history, setHistory] = useState<HistoryItem[]>(INITIAL_HISTORY);
  const [downloads, setDownloads] = useState<DownloadItem[]>(INITIAL_DOWNLOADS);
  const [shortcuts, setShortcuts] = useState<ShortcutItem[]>(QUICK_SHORTCUTS);
  const [extensions, setExtensions] = useState<ExtensionItem[]>(INITIAL_EXTENSIONS);

  const [showBookmarksBar, setShowBookmarksBar] = useState(true);
  const [showDevTools, setShowDevTools] = useState(false);
  const [showFindInPage, setShowFindInPage] = useState(false);
  const [showCustomizeModal, setShowCustomizeModal] = useState(false);
  const [zoomLevel, setZoomLevel] = useState(100);

  const activeTab = tabs.find((t) => t.id === activeTabId) || tabs[0];

  // Helper to format tab title from URL
  const formatTitleFromUrl = (url: string): string => {
    if (url === 'anka://newtab') return 'Yeni Sekme';
    if (url === 'anka://settings') return 'Ayarlar';
    if (url === 'anka://extensions') return 'Uzantılar';
    if (url === 'anka://history') return 'Geçmiş';
    if (url === 'anka://downloads') return 'İndirilenler';
    if (url === 'anka://bookmarks') return 'Yer İmleri';
    if (url === 'anka://incognito') return 'Gizli Sekme';
    if (url.includes('google.com/search')) {
      const q = new URLSearchParams(url.split('?')[1] || '').get('q') || 'Arama';
      return `${q} - Google'da Ara`;
    }
    if (url.includes('google.com')) return 'Google';
    if (url.includes('youtube.com')) return 'YouTube';
    if (url.includes('wikipedia.org')) return 'Vikipedi: Özgür Ansiklopedi';
    if (url.includes('github.com')) return 'GitHub';
    return url.replace(/^https?:\/\//, '').split('/')[0];
  };

  // Navigate current tab
  const handleNavigate = useCallback(
    (url: string) => {
      setTabs((prev) =>
        prev.map((t) => {
          if (t.id === activeTabId) {
            const newHistory = [...t.history.slice(0, t.historyIndex + 1), url];
            const newTitle = formatTitleFromUrl(url);

            return {
              ...t,
              url,
              title: newTitle,
              isLoading: true,
              history: newHistory,
              historyIndex: newHistory.length - 1,
            };
          }
          return t;
        })
      );

      // Record to history if not internal newtab or incognito
      if (url !== 'anka://newtab' && !activeTab.isIncognito) {
        const now = new Date();
        const timeStr = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
        setHistory((prev) => [
          {
            id: `hist-${Date.now()}`,
            title: formatTitleFromUrl(url),
            url,
            timestamp: 'Bugün',
            timeStr,
          },
          ...prev,
        ]);
      }

      // Finish loading after slight simulated network latency
      setTimeout(() => {
        setTabs((prev) =>
          prev.map((t) => (t.id === activeTabId ? { ...t, isLoading: false } : t))
        );
      }, 350);
    },
    [activeTabId, activeTab.isIncognito]
  );

  // New Tab
  const handleNewTab = useCallback(
    (customUrl?: string, isIncognito = false) => {
      const newId = `tab-${Date.now()}`;
      const url = customUrl || (isIncognito ? 'anka://incognito' : 'anka://newtab');
      const newTab: Tab = {
        id: newId,
        title: isIncognito ? 'Gizli Sekme' : formatTitleFromUrl(url),
        url,
        isLoading: false,
        isPinned: false,
        history: [url],
        historyIndex: 0,
        isIncognito,
      };

      setTabs((prev) => [...prev, newTab]);
      setActiveTabId(newId);
    },
    []
  );

  // Close Tab
  const handleCloseTab = useCallback(
    (id: string, e?: React.MouseEvent) => {
      if (e) e.stopPropagation();
      if (tabs.length === 1) {
        // If closing last tab, reset to new tab
        handleNewTab();
        setTabs((prev) => prev.filter((t) => t.id !== id));
        return;
      }

      const index = tabs.findIndex((t) => t.id === id);
      const remaining = tabs.filter((t) => t.id !== id);
      setTabs(remaining);

      if (id === activeTabId) {
        const nextActive = remaining[Math.max(0, index - 1)];
        setActiveTabId(nextActive.id);
      }
    },
    [tabs, activeTabId, handleNewTab]
  );

  // History Back / Forward
  const handleBack = () => {
    if (!activeTab || activeTab.historyIndex <= 0) return;
    const newIndex = activeTab.historyIndex - 1;
    const targetUrl = activeTab.history[newIndex];
    setTabs((prev) =>
      prev.map((t) =>
        t.id === activeTabId
          ? {
              ...t,
              url: targetUrl,
              title: formatTitleFromUrl(targetUrl),
              historyIndex: newIndex,
            }
          : t
      )
    );
  };

  const handleForward = () => {
    if (!activeTab || activeTab.historyIndex >= activeTab.history.length - 1) return;
    const newIndex = activeTab.historyIndex + 1;
    const targetUrl = activeTab.history[newIndex];
    setTabs((prev) =>
      prev.map((t) =>
        t.id === activeTabId
          ? {
              ...t,
              url: targetUrl,
              title: formatTitleFromUrl(targetUrl),
              historyIndex: newIndex,
            }
          : t
      )
    );
  };

  // Reload current tab
  const handleReload = () => {
    setTabs((prev) =>
      prev.map((t) => (t.id === activeTabId ? { ...t, isLoading: true } : t))
    );
    setTimeout(() => {
      setTabs((prev) =>
        prev.map((t) => (t.id === activeTabId ? { ...t, isLoading: false } : t))
      );
    }, 400);
  };

  // Bookmarks
  const isCurrentBookmarked = bookmarks.some((b) => b.url === activeTab?.url);

  const handleSaveBookmark = (title: string, url: string) => {
    if (bookmarks.some((b) => b.url === url)) {
      setBookmarks((prev) => prev.map((b) => (b.url === url ? { ...b, title } : b)));
    } else {
      setBookmarks((prev) => [
        ...prev,
        {
          id: `bm-${Date.now()}`,
          title: title || formatTitleFromUrl(url),
          url,
          icon: '⭐',
        },
      ]);
    }
  };

  const handleRemoveBookmark = (url: string) => {
    setBookmarks((prev) => prev.filter((b) => b.url !== url));
  };

  const handleDeleteBookmarkById = (id: string) => {
    setBookmarks((prev) => prev.filter((b) => b.id !== id));
  };

  // History operations
  const handleDeleteHistoryItem = (id: string) => {
    setHistory((prev) => prev.filter((h) => h.id !== id));
  };

  const handleClearHistory = () => {
    setHistory([]);
  };

  // Downloads operations
  const handleToggleDownloadStatus = (id: string) => {
    setDownloads((prev) =>
      prev.map((d) =>
        d.id === id
          ? {
              ...d,
              status: d.status === 'downloading' ? 'paused' : 'downloading',
            }
          : d
      )
    );
  };

  const handleRemoveDownload = (id: string) => {
    setDownloads((prev) => prev.filter((d) => d.id !== id));
  };

  // Extensions operations
  const handleToggleExtension = (id: string) => {
    setExtensions((prev) =>
      prev.map((ext) => (ext.id === id ? { ...ext, enabled: !ext.enabled } : ext))
    );
  };

  const handleRemoveExtension = (id: string) => {
    setExtensions((prev) => prev.filter((ext) => ext.id !== id));
  };

  // Zoom handlers
  const handleZoomChange = (delta: number) => {
    setZoomLevel((prev) => Math.min(200, Math.max(50, prev + delta)));
  };

  const handleResetZoom = () => {
    setZoomLevel(100);
  };

  // Dark mode quick toggle
  const handleToggleDarkMode = () => {
    if (theme.isDark) {
      setTheme(INITIAL_THEMES[0]); // light
    } else {
      setTheme(INITIAL_THEMES[1]); // dark
    }
  };

  // Global Keyboard Shortcuts
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      // Ctrl+T or Cmd+T: New Tab
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 't') {
        e.preventDefault();
        handleNewTab();
      }
      // Ctrl+W or Cmd+W: Close Tab
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'w') {
        e.preventDefault();
        handleCloseTab(activeTabId);
      }
      // Ctrl+H: History
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'h') {
        e.preventDefault();
        handleNavigate('anka://history');
      }
      // Ctrl+J: Downloads
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'j') {
        e.preventDefault();
        handleNavigate('anka://downloads');
      }
      // Ctrl+F: Find
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f') {
        e.preventDefault();
        setShowFindInPage((prev) => !prev);
      }
      // F12: DevTools
      else if (e.key === 'F12') {
        e.preventDefault();
        setShowDevTools((prev) => !prev);
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [handleNewTab, handleCloseTab, activeTabId, handleNavigate]);

  return (
    <div
      className={`flex flex-col h-screen w-screen overflow-hidden ${
        theme.isDark ? 'dark' : ''
      }`}
      style={{
        backgroundColor: theme.tabStripBg,
      }}
    >
      {/* 1. Chrome Tab Strip (Clean, without OS window minimize buttons) */}
      <TabBar
        tabs={tabs}
        activeTabId={activeTabId}
        theme={theme}
        onSelectTab={setActiveTabId}
        onCloseTab={handleCloseTab}
        onNewTab={() => handleNewTab()}
      />

      {/* 2. Chrome Navigation Toolbar */}
      <Toolbar
        currentTab={activeTab}
        theme={theme}
        isBookmarked={isCurrentBookmarked}
        zoomLevel={zoomLevel}
        extensions={extensions}
        onToggleExtension={handleToggleExtension}
        onNavigate={handleNavigate}
        onBack={handleBack}
        onForward={handleForward}
        onReload={handleReload}
        onHome={() => handleNavigate('anka://newtab')}
        onSaveBookmark={handleSaveBookmark}
        onRemoveBookmark={handleRemoveBookmark}
        onZoomChange={handleZoomChange}
        onResetZoom={handleResetZoom}
        onToggleDevTools={() => setShowDevTools(!showDevTools)}
        onOpenFindInPage={() => setShowFindInPage(true)}
        onToggleIncognito={() => handleNewTab('anka://incognito', true)}
        onToggleDarkMode={handleToggleDarkMode}
      />

      {/* 3. Chrome Bookmarks Bar */}
      {showBookmarksBar && (
        <BookmarksBar
          bookmarks={bookmarks}
          theme={theme}
          onNavigate={handleNavigate}
          onOpenBookmarksManager={() => handleNavigate('anka://bookmarks')}
          onAddBookmark={(title, url) => handleSaveBookmark(title, url)}
        />
      )}

      {/* 4. Page Viewport (Content Area) */}
      <main
        className="relative flex-1 w-full overflow-hidden transition-transform duration-100"
        style={{
          transform: zoomLevel !== 100 ? `scale(${zoomLevel / 100})` : 'none',
          transformOrigin: 'top left',
          width: zoomLevel !== 100 ? `${(100 / zoomLevel) * 100}%` : '100%',
          height: zoomLevel !== 100 ? `${(100 / zoomLevel) * 100}%` : '100%',
        }}
      >
        {/* Find in Page (Ctrl+F) */}
        {showFindInPage && (
          <FindInPage theme={theme} onClose={() => setShowFindInPage(false)} />
        )}

        {/* View Routing */}
        {activeTab.url === 'anka://newtab' ? (
          <NewTabPage
            onNavigate={handleNavigate}
            onOpenCustomize={() => setShowCustomizeModal(true)}
            theme={theme}
            shortcuts={shortcuts}
            onAddShortcut={(name, url) =>
              setShortcuts((prev) => [
                ...prev,
                {
                  name,
                  url,
                  char: name[0].toUpperCase(),
                  bg: '#1A73E8',
                },
              ])
            }
          />
        ) : activeTab.url === 'anka://settings' ? (
          <SettingsPage
            theme={theme}
            onSelectTheme={setTheme}
            showBookmarksBar={showBookmarksBar}
            onToggleBookmarksBar={() => setShowBookmarksBar(!showBookmarksBar)}
            onClearHistory={handleClearHistory}
            onNavigate={handleNavigate}
          />
        ) : activeTab.url === 'anka://extensions' ? (
          <ExtensionsPage
            theme={theme}
            extensions={extensions}
            onToggleExtension={handleToggleExtension}
            onRemoveExtension={handleRemoveExtension}
            onNavigate={handleNavigate}
          />
        ) : activeTab.url === 'anka://history' ? (
          <HistoryPage
            theme={theme}
            history={history}
            onNavigate={handleNavigate}
            onDeleteItem={handleDeleteHistoryItem}
            onClearAll={handleClearHistory}
          />
        ) : activeTab.url === 'anka://downloads' ? (
          <DownloadsPage
            theme={theme}
            downloads={downloads}
            onToggleStatus={handleToggleDownloadStatus}
            onRemoveDownload={handleRemoveDownload}
            onClearDownloads={() => setDownloads([])}
          />
        ) : activeTab.url === 'anka://bookmarks' ? (
          <BookmarksManagerPage
            theme={theme}
            bookmarks={bookmarks}
            onNavigate={handleNavigate}
            onDeleteBookmark={handleDeleteBookmarkById}
            onAddBookmark={handleSaveBookmark}
          />
        ) : (
          <WebPageView
            url={activeTab.url}
            theme={theme}
            onNavigate={handleNavigate}
            isIncognito={activeTab.isIncognito}
          />
        )}
      </main>

      {/* 5. Docked Chrome DevTools (F12) */}
      {showDevTools && (
        <DevTools
          currentUrl={activeTab.url}
          onClose={() => setShowDevTools(false)}
        />
      )}

      {/* 6. Customize Theme & Appearance Modal */}
      {showCustomizeModal && (
        <CustomizeModal
          theme={theme}
          onSelectTheme={setTheme}
          onClose={() => setShowCustomizeModal(false)}
        />
      )}
    </div>
  );
}
