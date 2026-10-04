export interface Tab {
  id: string;
  title: string;
  url: string;
  favicon?: string;
  isLoading: boolean;
  isPinned: boolean;
  history: string[];
  historyIndex: number;
  isIncognito?: boolean;
}

export interface Bookmark {
  id: string;
  title: string;
  url: string;
  icon?: string;
  folder?: string;
}

export interface ShortcutItem {
  name: string;
  url: string;
  icon?: string;
  char: string;
  bg: string;
}

export interface DownloadItem {
  id: string;
  filename: string;
  url: string;
  size: string;
  progress: number;
  status: 'completed' | 'downloading' | 'paused';
  timestamp: string;
}

export interface HistoryItem {
  id: string;
  title: string;
  url: string;
  timestamp: string;
  timeStr: string;
}

export interface BrowserTheme {
  id: string;
  name: string;
  isDark: boolean;
  tabStripBg: string;
  tabActiveBg: string;
  tabInactiveText: string;
  tabActiveText: string;
  toolbarBg: string;
  omniboxBg: string;
  omniboxBorder: string;
  textPrimary: string;
  textSecondary: string;
  accentColor: string;
  borderColor: string;
  pageBg: string;
}

export interface ExtensionItem {
  id: string;
  name: string;
  version: string;
  description: string;
  icon: string;
  enabled: boolean;
  canRemove?: boolean;
}

export type DevToolsTab = 'elements' | 'console' | 'network' | 'application';
