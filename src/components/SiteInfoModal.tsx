import React from 'react';
import { Lock, CheckCircle2, Cookie, Sliders, ExternalLink, X } from 'lucide-react';
import { BrowserTheme } from '../types/browser';

interface SiteInfoModalProps {
  url: string;
  theme: BrowserTheme;
  onClose: () => void;
}

export const SiteInfoModal: React.FC<SiteInfoModalProps> = ({ url, theme, onClose }) => {
  const isInternal = url.startsWith('anka://');
  const domain = isInternal ? url : url.replace(/^https?:\/\//, '').split('/')[0];

  return (
    <div className="absolute top-12 left-4 z-50 w-80 rounded-xl shadow-2xl border p-4 text-xs select-none"
      style={{
        backgroundColor: theme.toolbarBg,
        borderColor: theme.borderColor,
        color: theme.textPrimary,
      }}
    >
      <div className="flex items-center justify-between pb-3 border-b" style={{ borderColor: theme.borderColor }}>
        <div className="flex items-center gap-2">
          <div className="w-6 h-6 rounded-full bg-emerald-500/15 text-emerald-500 flex items-center justify-center">
            <Lock size={14} />
          </div>
          <div>
            <h4 className="font-bold text-xs">Bağlantı güvenli</h4>
            <p className="text-[10px] text-neutral-400 font-mono truncate max-w-[190px]">{domain}</p>
          </div>
        </div>
        <button
          onClick={onClose}
          className="p-1 rounded hover:bg-black/10 dark:hover:bg-white/10 text-neutral-400"
        >
          <X size={14} />
        </button>
      </div>

      <div className="py-3 space-y-3">
        <div className="flex items-start gap-2.5">
          <CheckCircle2 size={16} className="text-emerald-500 shrink-0 mt-0.5" />
          <div>
            <div className="font-semibold text-xs">Geçerli Sertifika (TLS 1.3)</div>
            <div className="text-[11px] text-neutral-400">Google Trust Services tarafından onaylandı.</div>
          </div>
        </div>

        <div className="flex items-start gap-2.5">
          <Cookie size={16} className="text-amber-500 shrink-0 mt-0.5" />
          <div>
            <div className="font-semibold text-xs">Çerezler ve Site Verileri</div>
            <div className="text-[11px] text-neutral-400">12 çerez kullanımda. Üçüncü taraf çerezler engellendi.</div>
          </div>
        </div>

        <div className="flex items-start gap-2.5">
          <Sliders size={16} className="text-blue-500 shrink-0 mt-0.5" />
          <div>
            <div className="font-semibold text-xs">Site Ayarları</div>
            <div className="text-[11px] text-neutral-400">Konum: Sor, Bildirimler: İzin verildi, Mikrofon: Engellendi</div>
          </div>
        </div>
      </div>

      <div className="pt-2 border-t flex justify-end" style={{ borderColor: theme.borderColor }}>
        <button
          onClick={onClose}
          className="px-3 py-1.5 font-semibold text-[11px] bg-blue-600 text-white rounded-lg hover:bg-blue-700"
        >
          Tamam
        </button>
      </div>
    </div>
  );
};
