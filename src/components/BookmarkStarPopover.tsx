import React, { useState } from 'react';
import { Bookmark, BrowserTheme } from '../types/browser';
import { Star, Check, Trash2, X } from 'lucide-react';

interface BookmarkStarPopoverProps {
  currentUrl: string;
  currentTitle: string;
  theme: BrowserTheme;
  isBookmarked: boolean;
  onSaveBookmark: (title: string, url: string) => void;
  onRemoveBookmark: (url: string) => void;
  onClose: () => void;
}

export const BookmarkStarPopover: React.FC<BookmarkStarPopoverProps> = ({
  currentUrl,
  currentTitle,
  theme,
  isBookmarked,
  onSaveBookmark,
  onRemoveBookmark,
  onClose,
}) => {
  const [title, setTitle] = useState(currentTitle);
  const [folder, setFolder] = useState('Yer İmleri Çubuğu');

  const handleDone = () => {
    onSaveBookmark(title, currentUrl);
    onClose();
  };

  const handleRemove = () => {
    onRemoveBookmark(currentUrl);
    onClose();
  };

  return (
    <div
      className="absolute top-12 right-16 z-50 w-80 rounded-xl shadow-2xl border p-4 text-xs select-none"
      style={{
        backgroundColor: theme.toolbarBg,
        borderColor: theme.borderColor,
        color: theme.textPrimary,
      }}
    >
      <div className="flex items-center justify-between pb-3 border-b" style={{ borderColor: theme.borderColor }}>
        <div className="flex items-center gap-2">
          <Star size={16} className="text-blue-500 fill-blue-500" />
          <h4 className="font-bold text-xs">
            {isBookmarked ? 'Yer İşareti Düzenle' : 'Yer İşareti Eklendi'}
          </h4>
        </div>
        <button onClick={onClose} className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400">
          <X size={14} />
        </button>
      </div>

      <div className="py-3 space-y-3">
        <div>
          <label className="block text-[11px] font-medium text-neutral-400 mb-1">Ad</label>
          <input
            type="text"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            className="w-full text-xs px-2.5 py-1.5 rounded-lg border outline-none focus:border-blue-500"
            style={{
              backgroundColor: theme.omniboxBg,
              borderColor: theme.borderColor,
              color: theme.textPrimary,
            }}
          />
        </div>

        <div>
          <label className="block text-[11px] font-medium text-neutral-400 mb-1">Klasör</label>
          <select
            value={folder}
            onChange={(e) => setFolder(e.target.value)}
            className="w-full text-xs px-2.5 py-1.5 rounded-lg border outline-none cursor-pointer"
            style={{
              backgroundColor: theme.omniboxBg,
              borderColor: theme.borderColor,
              color: theme.textPrimary,
            }}
          >
            <option>Yer İmleri Çubuğu</option>
            <option>Diğer Yer İmleri</option>
            <option>Mobil Yer İmleri</option>
          </select>
        </div>
      </div>

      <div className="pt-2 border-t flex items-center justify-between" style={{ borderColor: theme.borderColor }}>
        {isBookmarked ? (
          <button
            onClick={handleRemove}
            className="flex items-center gap-1 text-red-500 hover:underline text-[11px] font-medium"
          >
            <Trash2 size={12} />
            <span>Kaldır</span>
          </button>
        ) : (
          <span />
        )}

        <div className="flex items-center gap-2">
          <button
            onClick={onClose}
            className="px-3 py-1.5 text-[11px] font-medium rounded-lg hover:bg-black/5 dark:hover:bg-white/10"
          >
            İptal
          </button>
          <button
            onClick={handleDone}
            className="px-3.5 py-1.5 font-semibold text-[11px] bg-blue-600 text-white rounded-lg hover:bg-blue-700 shadow-sm"
          >
            Bitti
          </button>
        </div>
      </div>
    </div>
  );
};
