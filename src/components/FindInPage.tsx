import React, { useState } from 'react';
import { BrowserTheme } from '../types/browser';
import { ChevronUp, ChevronDown, X } from 'lucide-react';

interface FindInPageProps {
  theme: BrowserTheme;
  onClose: () => void;
}

export const FindInPage: React.FC<FindInPageProps> = ({ theme, onClose }) => {
  const [searchTerm, setSearchTerm] = useState('');
  const [matchCount, setMatchCount] = useState(searchTerm ? 3 : 0);
  const [currentIndex, setCurrentIndex] = useState(1);

  const handleNext = () => {
    if (matchCount > 0) {
      setCurrentIndex((prev) => (prev % matchCount) + 1);
    }
  };

  const handlePrev = () => {
    if (matchCount > 0) {
      setCurrentIndex((prev) => (prev === 1 ? matchCount : prev - 1));
    }
  };

  return (
    <div
      className="absolute top-2 right-6 z-40 flex items-center rounded-lg shadow-xl border px-3 py-1.5 text-xs animate-in fade-in slide-in-from-top-2"
      style={{
        backgroundColor: theme.toolbarBg,
        borderColor: theme.borderColor,
        color: theme.textPrimary,
      }}
    >
      <input
        type="text"
        autoFocus
        value={searchTerm}
        onChange={(e) => {
          setSearchTerm(e.target.value);
          setMatchCount(e.target.value ? Math.floor(Math.random() * 5) + 1 : 0);
          setCurrentIndex(1);
        }}
        placeholder="Sayfada bul"
        className="w-40 bg-transparent outline-none text-xs"
        style={{ color: theme.textPrimary }}
      />

      <span className="text-[11px] text-neutral-400 font-mono px-2 tabular-nums">
        {searchTerm ? `${currentIndex}/${matchCount}` : '0/0'}
      </span>

      <div className="flex items-center gap-1 border-l pl-2" style={{ borderColor: theme.borderColor }}>
        <button
          onClick={handlePrev}
          disabled={!searchTerm}
          title="Önceki eşleşme (Shift+Enter)"
          className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 disabled:opacity-30"
        >
          <ChevronUp size={14} />
        </button>
        <button
          onClick={handleNext}
          disabled={!searchTerm}
          title="Sonraki eşleşme (Enter)"
          className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 disabled:opacity-30"
        >
          <ChevronDown size={14} />
        </button>
        <button
          onClick={onClose}
          title="Kapat (Esc)"
          className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 ml-1 text-neutral-400 hover:text-neutral-200"
        >
          <X size={14} />
        </button>
      </div>
    </div>
  );
};
