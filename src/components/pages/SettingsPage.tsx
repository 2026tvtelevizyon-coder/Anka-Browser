import React, { useState } from 'react';
import { BrowserTheme } from '../../types/browser';
import { AnkaLogo } from '../AnkaLogo';
import {
  User,
  Shield,
  Palette,
  Search,
  Globe,
  Clock,
  Info,
  Sliders,
  CheckCircle2,
  Trash2,
  Puzzle,
} from 'lucide-react';
import { INITIAL_THEMES } from '../../data/initialData';

interface SettingsPageProps {
  theme: BrowserTheme;
  onSelectTheme: (theme: BrowserTheme) => void;
  showBookmarksBar: boolean;
  onToggleBookmarksBar: () => void;
  onClearHistory: () => void;
  onNavigate?: (url: string) => void;
}

export const SettingsPage: React.FC<SettingsPageProps> = ({
  theme,
  onSelectTheme,
  showBookmarksBar,
  onToggleBookmarksBar,
  onClearHistory,
  onNavigate,
}) => {
  const [activeSection, setActiveSection] = useState<'profile' | 'appearance' | 'search' | 'privacy' | 'about'>('appearance');
  const [searchEngine, setSearchEngine] = useState('Google');
  const [hardwareAccel, setHardwareAccel] = useState(true);
  const [clearedNotice, setClearedNotice] = useState(false);

  const handleClearData = () => {
    onClearHistory();
    setClearedNotice(true);
    setTimeout(() => setClearedNotice(false), 3000);
  };

  return (
    <div
      className="flex h-full w-full overflow-hidden text-sm"
      style={{ backgroundColor: theme.pageBg, color: theme.textPrimary }}
    >
      {/* Settings Left Sidebar */}
      <div
        className="w-64 shrink-0 border-r flex flex-col p-4 select-none"
        style={{
          borderColor: theme.borderColor,
          backgroundColor: theme.toolbarBg,
        }}
      >
        <div className="flex items-center gap-3 px-3 py-3 mb-4">
          <AnkaLogo size={32} />
          <div>
            <h2 className="font-bold text-base tracking-tight leading-none">Ayarlar</h2>
            <span className="text-[10px] text-neutral-500 font-mono">anka://settings</span>
          </div>
        </div>

        <nav className="space-y-1">
          <button
            onClick={() => setActiveSection('appearance')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold transition-colors ${
              activeSection === 'appearance'
                ? 'bg-blue-600/15 text-blue-600 dark:text-blue-400'
                : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-80'
            }`}
          >
            <Palette size={16} />
            <span>Görünüm ve Temalar</span>
          </button>

          <button
            onClick={() => setActiveSection('search')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold transition-colors ${
              activeSection === 'search'
                ? 'bg-blue-600/15 text-blue-600 dark:text-blue-400'
                : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-80'
            }`}
          >
            <Search size={16} />
            <span>Arama Motoru</span>
          </button>

          <button
            onClick={() => setActiveSection('privacy')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold transition-colors ${
              activeSection === 'privacy'
                ? 'bg-blue-600/15 text-blue-600 dark:text-blue-400'
                : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-80'
            }`}
          >
            <Shield size={16} />
            <span>Gizlilik ve Güvenlik</span>
          </button>

          <button
            onClick={() => setActiveSection('profile')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold transition-colors ${
              activeSection === 'profile'
                ? 'bg-blue-600/15 text-blue-600 dark:text-blue-400'
                : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-80'
            }`}
          >
            <User size={16} />
            <span>Kullanıcı Profili</span>
          </button>

          {onNavigate && (
            <button
              onClick={() => onNavigate('anka://extensions')}
              className="w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold hover:bg-black/5 dark:hover:bg-white/5 opacity-80 transition-colors"
            >
              <Puzzle size={16} />
              <span>Uzantılar</span>
            </button>
          )}

          <button
            onClick={() => setActiveSection('about')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-xs font-semibold transition-colors ${
              activeSection === 'about'
                ? 'bg-blue-600/15 text-blue-600 dark:text-blue-400'
                : 'hover:bg-black/5 dark:hover:bg-white/5 opacity-80'
            }`}
          >
            <Info size={16} />
            <span>Anka Browser Hakkında</span>
          </button>
        </nav>
      </div>

      {/* Main Settings Content Area */}
      <div className="flex-1 overflow-y-auto p-8 max-w-3xl">
        {activeSection === 'appearance' && (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold mb-1">Görünüm</h3>
              <p className="text-xs text-neutral-500">Tarayıcınızın renk paletini, tema ve araç çubuğu düzenini seçin.</p>
            </div>

            {/* Theme selector */}
            <div
              className="p-5 rounded-xl border space-y-4"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
            >
              <h4 className="text-sm font-semibold">Tema Seçimi</h4>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                {INITIAL_THEMES.map((th) => {
                  const isCurrent = theme.id === th.id;
                  return (
                    <button
                      key={th.id}
                      onClick={() => onSelectTheme(th)}
                      className={`flex flex-col items-center p-3 rounded-lg border text-center transition-all ${
                        isCurrent
                          ? 'border-blue-500 ring-2 ring-blue-500/20 shadow-md'
                          : 'border-black/10 dark:border-white/10 hover:border-black/20 dark:hover:border-white/20'
                      }`}
                    >
                      <div
                        className="w-full h-12 rounded mb-2 border flex items-center justify-center overflow-hidden relative shadow-inner"
                        style={{ backgroundColor: th.tabStripBg, borderColor: th.borderColor }}
                      >
                        <div
                          className="w-3/4 h-6 rounded-t shadow-xs flex items-center px-1 text-[9px] font-medium"
                          style={{ backgroundColor: th.tabActiveBg, color: th.tabActiveText }}
                        >
                          Sekme
                        </div>
                      </div>
                      <span className="text-xs font-semibold">{th.name}</span>
                      {isCurrent && (
                        <span className="text-[10px] text-blue-500 font-bold mt-1 flex items-center gap-1">
                          <CheckCircle2 size={12} /> Seçili
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Toggles */}
            <div
              className="p-5 rounded-xl border divide-y divide-black/10 dark:divide-white/10"
              style={{
                backgroundColor: theme.toolbarBg,
                borderColor: theme.borderColor,
              }}
            >
              <div className="flex items-center justify-between py-3 first:pt-0">
                <div>
                  <div className="font-semibold text-xs">Yer İşaretleri Çubuğunu Göster</div>
                  <div className="text-[11px] text-neutral-500">Sekmelerin altında hızlı yer imleri şeridini görüntüler</div>
                </div>
                <input
                  type="checkbox"
                  checked={showBookmarksBar}
                  onChange={onToggleBookmarksBar}
                  className="w-4 h-4 rounded text-blue-600 accent-blue-600 cursor-pointer"
                />
              </div>

              <div className="flex items-center justify-between py-3">
                <div>
                  <div className="font-semibold text-xs">Yazı Tipi Boyutu</div>
                  <div className="text-[11px] text-neutral-500">Web sayfalarında varsayılan metin ölçeği</div>
                </div>
                <select
                  className="text-xs px-2.5 py-1 rounded border outline-none cursor-pointer"
                  style={{ backgroundColor: theme.omniboxBg, borderColor: theme.borderColor }}
                  defaultValue="Orta"
                >
                  <option>Çok Küçük</option>
                  <option>Küçük</option>
                  <option>Orta (Önerilen)</option>
                  <option>Büyük</option>
                  <option>Çok Büyük</option>
                </select>
              </div>

              <div className="flex items-center justify-between py-3 last:pb-0">
                <div>
                  <div className="font-semibold text-xs">Donanım Hızlandırma</div>
                  <div className="text-[11px] text-neutral-500">Mümkün olduğunda grafik işlemcisini (GPU) kullan</div>
                </div>
                <input
                  type="checkbox"
                  checked={hardwareAccel}
                  onChange={(e) => setHardwareAccel(e.target.checked)}
                  className="w-4 h-4 rounded text-blue-600 accent-blue-600 cursor-pointer"
                />
              </div>
            </div>
          </div>
        )}

        {activeSection === 'search' && (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold mb-1">Arama Motoru</h3>
              <p className="text-xs text-neutral-500">Adres çubuğunda yapılan aramalarda kullanılan varsayılan motoru belirleyin.</p>
            </div>

            <div
              className="p-5 rounded-xl border space-y-4"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
            >
              <div className="flex items-center justify-between">
                <div>
                  <div className="font-semibold text-xs">Adres çubuğunda kullanılan arama motoru</div>
                  <div className="text-[11px] text-neutral-500">Aramalar doğrudan bu servis üzerinden açılır</div>
                </div>
                <select
                  value={searchEngine}
                  onChange={(e) => setSearchEngine(e.target.value)}
                  className="text-xs px-3 py-1.5 rounded-lg border font-medium outline-none cursor-pointer"
                  style={{ backgroundColor: theme.omniboxBg, borderColor: theme.borderColor }}
                >
                  <option value="Google">Google (Varsayılan)</option>
                  <option value="DuckDuckGo">DuckDuckGo (Gizlilik Odaklı)</option>
                  <option value="Bing">Microsoft Bing</option>
                  <option value="Yandex">Yandex</option>
                </select>
              </div>
            </div>
          </div>
        )}

        {activeSection === 'privacy' && (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold mb-1">Gizlilik ve Güvenlik</h3>
              <p className="text-xs text-neutral-500">Tarama verilerini yönetin ve gizlilik tercihlerinizi düzenleyin.</p>
            </div>

            <div
              className="p-5 rounded-xl border space-y-4"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
            >
              <div className="flex items-center justify-between">
                <div>
                  <div className="font-semibold text-xs">Tarama Verilerini Temizle</div>
                  <div className="text-[11px] text-neutral-500">Geçmişi, çerezleri, önbelleğe alınmış resimleri ve indirme listesini sil</div>
                </div>
                <button
                  onClick={handleClearData}
                  className="flex items-center gap-2 px-3 py-1.5 text-xs font-semibold text-red-600 border border-red-500/30 rounded-lg hover:bg-red-500/10 transition-colors"
                >
                  <Trash2 size={14} />
                  <span>Verileri Temizle</span>
                </button>
              </div>

              {clearedNotice && (
                <div className="p-2.5 rounded bg-emerald-500/15 text-emerald-600 dark:text-emerald-400 text-xs font-medium flex items-center gap-2">
                  <CheckCircle2 size={15} />
                  <span>Tarama geçmişi ve önbellek başarıyla temizlendi!</span>
                </div>
              )}
            </div>
          </div>
        )}

        {activeSection === 'profile' && (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold mb-1">Kullanıcı Profili</h3>
              <p className="text-xs text-neutral-500">Yerel tarayıcı profili ve ayarları.</p>
            </div>

            <div
              className="p-5 rounded-xl border flex items-center justify-between"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
            >
              <div className="flex items-center gap-4">
                <div className="w-12 h-12 rounded-full bg-neutral-200 dark:bg-neutral-700 text-neutral-600 dark:text-neutral-300 flex items-center justify-center shadow-xs">
                  <User size={24} />
                </div>
                <div>
                  <div className="font-bold text-sm">Profil 1</div>
                  <div className="text-xs text-neutral-500">Yerel Profil</div>
                  <div className="text-[11px] text-emerald-500 font-semibold mt-0.5">● Senkronizasyon açık</div>
                </div>
              </div>
              <button className="px-3 py-1.5 text-xs font-medium border rounded-lg hover:bg-black/5 dark:hover:bg-white/5 transition-colors">
                Profili Yönet
              </button>
            </div>
          </div>
        )}

        {activeSection === 'about' && (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold mb-1">Anka Browser Hakkında</h3>
              <p className="text-xs text-neutral-500">Tarayıcı sürümü ve sistem detayları.</p>
            </div>

            <div
              className="p-5 rounded-xl border space-y-4"
              style={{ backgroundColor: theme.toolbarBg, borderColor: theme.borderColor }}
            >
              <div className="flex items-center gap-4">
                <AnkaLogo size={56} glow />
                <div>
                  <h4 className="text-base font-bold">Anka Browser</h4>
                  <p className="text-xs text-neutral-500 font-mono mt-0.5">
                    Sürüm 128.0.6613.120 (Resmi Derleme) (64 bit) - Chromium 128 Motoru
                  </p>
                  <div className="flex items-center gap-1.5 text-xs text-emerald-600 font-semibold mt-1">
                    <CheckCircle2 size={14} />
                    <span>Anka Browser güncel durumda</span>
                  </div>
                </div>
              </div>

              <hr style={{ borderColor: theme.borderColor }} />

              <p className="text-xs leading-relaxed text-neutral-500">
                Anka Browser, açık kaynak kodlu Chromium projesi üzerine kurulu, gizlilik odaklı, yüksek performanslı ve modern bir masaüstü internet tarayıcısıdır.
              </p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
