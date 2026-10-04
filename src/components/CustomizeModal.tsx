import React from 'react';
import { BrowserTheme } from '../types/browser';
import { INITIAL_THEMES } from '../data/initialData';
import { X, Check, Sparkles, Sun, Moon, Image } from 'lucide-react';

interface CustomizeModalProps {
  theme: BrowserTheme;
  onSelectTheme: (theme: BrowserTheme) => void;
  onClose: () => void;
}

export const CustomizeModal: React.FC<CustomizeModalProps> = ({ theme, onSelectTheme, onClose }) => {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-xs select-none">
      <div
        className="w-full max-w-lg rounded-2xl p-6 shadow-2xl border"
        style={{
          backgroundColor: theme.toolbarBg,
          borderColor: theme.borderColor,
          color: theme.textPrimary,
        }}
      >
        <div className="flex items-center justify-between pb-4 border-b" style={{ borderColor: theme.borderColor }}>
          <div className="flex items-center gap-2">
            <Sparkles size={18} className="text-amber-500" />
            <h3 className="text-base font-bold">Anka'yı Özelleştirin</h3>
          </div>
          <button onClick={onClose} className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400">
            <X size={16} />
          </button>
        </div>

        <div className="py-4 space-y-4">
          <p className="text-xs text-neutral-400 leading-relaxed">
            Chrome tarzı renk paletleri veya Anka'ya özel temalardan dilediğinizi seçin:
          </p>

          <div className="grid grid-cols-2 gap-3">
            {INITIAL_THEMES.map((th) => {
              const isSelected = theme.id === th.id;
              return (
                <button
                  key={th.id}
                  onClick={() => onSelectTheme(th)}
                  className={`p-3 rounded-xl border flex flex-col items-start gap-2 text-left transition-all ${
                    isSelected
                      ? 'border-blue-500 ring-2 ring-blue-500/20 shadow-md'
                      : 'border-black/10 dark:border-white/10 hover:border-black/25 dark:hover:border-white/25'
                  }`}
                  style={{ backgroundColor: th.toolbarBg }}
                >
                  <div className="flex items-center justify-between w-full">
                    <span className="text-xs font-bold" style={{ color: th.textPrimary }}>
                      {th.name}
                    </span>
                    {isSelected && (
                      <span className="w-4 h-4 rounded-full bg-blue-500 text-white flex items-center justify-center">
                        <Check size={10} />
                      </span>
                    )}
                  </div>

                  <div className="w-full h-8 rounded-lg border flex overflow-hidden shadow-xs" style={{ borderColor: th.borderColor }}>
                    <div className="w-1/3 h-full" style={{ backgroundColor: th.tabStripBg }} />
                    <div className="w-2/3 h-full flex items-center px-2" style={{ backgroundColor: th.omniboxBg }}>
                      <div className="w-full h-2 rounded bg-black/10 dark:bg-white/10" />
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </div>

        <div className="pt-4 border-t flex justify-end" style={{ borderColor: theme.borderColor }}>
          <button
            onClick={onClose}
            className="px-4 py-2 font-semibold text-xs bg-blue-600 text-white rounded-lg hover:bg-blue-700 shadow-sm"
          >
            Uygula ve Kapat
          </button>
        </div>
      </div>
    </div>
  );
};
