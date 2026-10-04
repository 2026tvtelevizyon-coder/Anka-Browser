/*
 * ANKA Browser — iç sayfa denetleyicileri (JavaScript)
 *
 * Her iç sayfa (body[data-page]) bu dosyadaki denetleyicilerden biriyle
 * eşleşir. Tüm veriler gerçek Android tarafındaki köprüden (AnkaInternal)
 * gelir; gösterilen bilgiler uydurma değildir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var PAGES = {

        // ------------------------------------------------------------ yeni sekme
        newtab: function (ctx) {
            var engine = ctx.init.searchEngineName || 'DuckDuckGo';
            var blocked = ctx.init.blockedCount || 0;

            ctx.main.innerHTML =
                '<section class="hero">' +
                '<div class="hero-glow" aria-hidden="true"></div>' +
                '<div class="nt-logo">' + ctx.phoenix +
                '<h1>ANKA</h1>' +
                '<p>Gizlilik odaklı tarayıcı</p></div>' +

                '<form class="nt-search" id="nt-form" role="search">' +
                '<span class="nt-search-icon">' + ctx.icons.search + '</span>' +
                '<input id="nt-input" type="text" autocomplete="off" enterkeyhint="go" ' +
                'inputmode="search" spellcheck="false" aria-label="Ara veya adres yaz" ' +
                'placeholder="Ara veya adres yaz">' +
                '<button class="nt-engine" type="button" id="nt-engine" ' +
                'title="Arama motorunu değiştir">' + ctx.esc(engine) + '</button>' +
                '</form>' +

                '<div class="nt-quick" id="nt-quick"></div>' +
                '<div class="nt-grid" id="nt-grid"></div>' +

                '<button class="nt-shield" data-url="anka://shield">' +
                '<span class="nt-shield-icon">' + ctx.icons.shield + '</span>' +
                '<span class="nt-shield-body"><b>ANKA Kalkanı açık</b>' +
                '<em>' + (blocked ? Number(blocked).toLocaleString('tr-TR') +
                    ' istek engellendi' : 'Reklam ve izleyiciler engelleniyor') + '</em></span>' +
                '<span class="nt-shield-go">' + ctx.icons.chevronRight + '</span></button>' +

                '<div class="nt-recent"><h2>Son sekmeler</h2>' +
                '<div class="anka-card" id="nt-tabs"></div></div>' +
                '</section>';

            var form = document.getElementById('nt-form');
            var input = document.getElementById('nt-input');
            form.addEventListener('submit', function (event) {
                event.preventDefault();
                var text = input.value.trim();
                if (!text) return;
                // Adres mi arama mı olduğuna ana aktivite karar verir (Urls.fromUserInput)
                ctx.call('openUrl', text);
            });
            document.getElementById('nt-engine').addEventListener('click', function (event) {
                event.preventDefault();
                ctx.call('openUrl', 'anka://settings');
            });

            document.getElementById('nt-quick').innerHTML = [
                { url: 'anka://history', icon: ctx.icons.history, label: 'Geçmiş' },
                { url: 'anka://bookmarks', icon: ctx.icons.bookmark, label: 'Yer imleri' },
                { url: 'anka://downloads', icon: ctx.icons.download, label: 'İndirmeler' },
                { url: 'anka://extensions', icon: ctx.icons.extension, label: 'Eklentiler' }
            ].map(function (item) {
                return '<button class="nt-quick-item" data-url="' + item.url + '">' +
                    '<span class="nt-quick-icon">' + item.icon + '</span>' +
                    '<span>' + ctx.esc(item.label) + '</span></button>';
            }).join('');

            var grid = document.getElementById('nt-grid');
            var sites = (ctx.call('getTopSites') || {}).items || [];
            if (!sites.length) {
                grid.innerHTML = '<div class="anka-hint center">Sık kullandığınız siteler burada görünecek.</div>';
            } else {
                grid.innerHTML = sites.slice(0, 8).map(function (site) {
                    var host = site.host || ctx.host(site.url);
                    return '<button class="nt-tile" data-url="' +
                        ctx.esc(site.url || ('https://' + host)) + '">' +
                        '<span class="circle" style="background:' + ctx.color(host) + '">' +
                        ctx.esc((host.charAt(0) || 'A').toUpperCase()) + '</span>' +
                        '<span class="nt-tile-host">' + ctx.esc(host) + '</span></button>';
                }).join('');
            }

            var list = document.getElementById('nt-tabs');
            var tabs = (ctx.call('getTabs') || {}).items || [];
            var others = tabs.filter(function (tab) { return !tab.active; });
            if (!others.length) {
                list.innerHTML = '<div class="anka-row"><div class="anka-row-body">' +
                    '<div class="anka-row-sub">Açık başka sekme yok</div></div></div>';
            } else {
                list.innerHTML = others.slice(0, 5).map(function (tab) {
                    return '<div class="anka-row tappable" data-tab-url="' +
                        ctx.esc(tab.realUrl || tab.url) + '">' +
                        '<div class="anka-row-icon" style="background:' +
                        (tab.incognito ? '#5F6368' : ctx.color(ctx.host(tab.url))) + '">' +
                        (tab.incognito ? '&#9673;' : ctx.esc(ctx.initials(tab.url))) + '</div>' +
                        '<div class="anka-row-body"><div class="anka-row-title">' +
                        ctx.esc(tab.title || 'Yeni sekme') + '</div>' +
                        '<div class="anka-row-sub">' + ctx.esc(tab.url) + '</div></div>' +
                        '<span class="anka-row-chevron">' + ctx.icons.chevronRight + '</span></div>';
                }).join('');
            }
            // Not: tıklamalar anka.js içindeki tek delegasyon noktasında karşılanır.
        },

        // ---------------------------------------------------------------- geçmiş
        history: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">Geçmiş</h1>' +
                '<p class="anka-subtitle">Ziyaret ettiğiniz sayfalar yalnızca bu cihazda saklanır.</p>' +
                '<div class="anka-searchbar">' + ctx.icons.search +
                '<input id="q" placeholder="Geçmişte ara"></div>' +
                '<div class="spread" style="margin-bottom:10px">' +
                '<span class="dim" id="count"></span>' +
                '<button class="anka-btn danger small" id="clear">Tüm geçmişi sil</button></div>' +
                '<div class="anka-card" id="list"></div>';

            var items = [];
            function load() {
                items = ((ctx.call('getHistory') || {}).items) || [];
                render('');
            }
            function render(query) {
                var needle = query.toLowerCase();
                var filtered = items.filter(function (item) {
                    return !needle || (item.title || '').toLowerCase().indexOf(needle) >= 0 ||
                        (item.url || '').toLowerCase().indexOf(needle) >= 0;
                });
                document.getElementById('count').textContent = filtered.length + ' kayıt';
                var list = document.getElementById('list');
                if (!filtered.length) {
                    list.innerHTML = '<div class="anka-empty">' + ctx.icons.history +
                        '<h3>Geçmiş boş</h3><p>Ziyaret ettiğiniz sayfalar burada listelenir.</p></div>';
                    return;
                }
                list.innerHTML = filtered.slice().reverse().map(function (item) {
                    return '<div class="anka-row">' +
                        '<div class="anka-row-icon" style="background:' + ctx.color(ctx.host(item.url)) + '">' +
                        ctx.esc(ctx.initials(item.url)) + '</div>' +
                        '<div class="anka-row-body tappable" data-url="' + ctx.esc(item.url) + '">' +
                        '<div class="anka-row-title">' + ctx.esc(item.title || ctx.host(item.url)) + '</div>' +
                        '<div class="anka-row-sub">' + ctx.esc(item.url) + ' · ' +
                        ctx.esc(item.date || ctx.date(item.time)) + '</div></div>' +
                        '<div class="anka-row-trailing">' +
                        '<button class="anka-icon-btn" data-del="' + ctx.esc(item.url) + '|' +
                        ctx.esc(item.time) + '" title="Sil">' + ctx.icons.delete + '</button></div></div>';
                }).join('');
            }
            document.getElementById('q').addEventListener('input', function (event) {
                render(event.target.value.trim());
            });
            document.getElementById('clear').addEventListener('click', function () {
                if (confirm('Tüm geçmiş silinsin mi?')) {
                    ctx.call('clearHistory');
                    ctx.toast('Geçmiş temizlendi');
                    load();
                }
            });
            document.getElementById('list').addEventListener('click', function (event) {
                var del = event.target.closest('[data-del]');
                if (del) {
                    var parts = del.getAttribute('data-del').split('|');
                    ctx.call('deleteHistory', parts[0], parts[1] || '');
                    load();
                }
                // satır tıklamaları anka.js delegasyonunda karşılanır
            });
            load();
        },

        // ------------------------------------------------------------- yer imleri
        bookmarks: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">Yer imleri</h1>' +
                '<p class="anka-subtitle">Kaydettiğiniz sayfalar.</p>' +
                '<div class="anka-card" id="list"></div>' +
                '<div class="anka-card mt" style="padding:14px">' +
                '<span class="anka-label">Yeni yer imi ekle</span>' +
                '<div class="anka-inline"><input class="anka-input" id="bm-title" placeholder="Başlık">' +
                '<input class="anka-input" id="bm-url" placeholder="https://..."></div>' +
                '<button class="anka-btn primary mt" id="bm-add">Ekle</button></div>';

            var items = [];
            function load() {
                items = ((ctx.call('getBookmarks') || {}).items) || [];
                var list = document.getElementById('list');
                if (!items.length) {
                    list.innerHTML = '<div class="anka-empty">' + ctx.icons.bookmark +
                        '<h3>Yer imi yok</h3><p>Adres çubuğundaki yıldız ile sayfa kaydedebilirsiniz.</p></div>';
                    return;
                }
                list.innerHTML = items.map(function (item) {
                    return '<div class="anka-row">' +
                        '<div class="anka-row-icon" style="background:' + ctx.color(ctx.host(item.url)) + '">' +
                        ctx.esc(ctx.initials(item.url)) + '</div>' +
                        '<div class="anka-row-body tappable" data-url="' + ctx.esc(item.url) + '">' +
                        '<div class="anka-row-title">' + ctx.esc(item.title || item.url) + '</div>' +
                        '<div class="anka-row-sub">' + ctx.esc(item.url) + '</div></div>' +
                        '<div class="anka-row-trailing">' +
                        '<button class="anka-icon-btn" data-url="' + ctx.esc(item.url) + '">' +
                        ctx.icons.open + '</button>' +
                        '<button class="anka-icon-btn" data-del="' + ctx.esc(item.url) + '">' +
                        ctx.icons.delete + '</button></div></div>';
                }).join('');
            }
            document.getElementById('bm-add').addEventListener('click', function () {
                var title = document.getElementById('bm-title').value.trim();
                var url = document.getElementById('bm-url').value.trim();
                if (!url) { ctx.toast('Adres gerekli'); return; }
                ctx.call('addBookmark', title || url, url);
                document.getElementById('bm-title').value = '';
                document.getElementById('bm-url').value = '';
                ctx.toast('Yer imi eklendi');
                load();
            });
            document.getElementById('list').addEventListener('click', function (event) {
                var del = event.target.closest('[data-del]');
                if (del) {
                    ctx.call('removeBookmark', del.getAttribute('data-del'));
                    load();
                    return;
                }
                // satır tıklamaları anka.js delegasyonunda karşılanır
            });
            load();
            ctx.on('bookmarksChanged', load);
        },

        // ------------------------------------------------------------ indirilenler
        downloads: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">İndirilenler</h1>' +
                '<p class="anka-subtitle">Android indirme yöneticisi ile kaydedilen dosyalar.</p>' +
                '<div class="spread" style="margin-bottom:10px"><span class="dim" id="count"></span>' +
                '<button class="anka-btn danger small" id="clear">Listeyi temizle</button></div>' +
                '<div class="anka-card" id="list"></div>';

            function statusChip(status) {
                if (status === 'completed') return '<span class="anka-chip ok">tamamlandı</span>';
                if (status === 'failed') return '<span class="anka-chip err">başarısız</span>';
                return '<span class="anka-chip warn">indiriliyor</span>';
            }
            function load() {
                var items = ((ctx.call('getDownloads') || {}).items) || [];
                document.getElementById('count').textContent = items.length + ' dosya';
                var list = document.getElementById('list');
                if (!items.length) {
                    list.innerHTML = '<div class="anka-empty">' + ctx.icons.download +
                        '<h3>İndirme yok</h3><p>İndirdiğiniz dosyalar burada görünür.</p></div>';
                    return;
                }
                list.innerHTML = items.slice().reverse().map(function (item) {
                    var title = item.fileName || ctx.host(item.url);
                    return '<div class="anka-row">' +
                        '<div class="anka-row-icon">' + ctx.icons.download + '</div>' +
                        '<div class="anka-row-body"><div class="anka-row-title">' + ctx.esc(title) +
                        '</div><div class="anka-row-sub">' + ctx.esc(ctx.host(item.url)) + ' · ' +
                        ctx.esc(item.path || '') + '</div>' +
                        '<div class="mt">' + statusChip(item.status) + '</div></div>' +
                        '<div class="anka-row-trailing">' +
                        '<button class="anka-icon-btn" data-open="' + ctx.esc(item.path || '') + '|' +
                        ctx.esc(item.mime || '') + '" title="Aç">' + ctx.icons.open + '</button>' +
                        '<button class="anka-icon-btn" data-del="' + item.id + '" title="Listeden çıkar">' +
                        ctx.icons.delete + '</button></div></div>';
                }).join('');
            }
            document.getElementById('clear').addEventListener('click', function () {
                ctx.call('clearDownloads');
                ctx.toast('İndirme listesi temizlendi');
                load();
            });
            document.getElementById('list').addEventListener('click', function (event) {
                var open = event.target.closest('[data-open]');
                if (open) {
                    var parts = open.getAttribute('data-open').split('|');
                    ctx.call('openDownload', parts[0], parts[1] || '');
                    return;
                }
                var del = event.target.closest('[data-del]');
                if (del) {
                    ctx.call('removeDownload', parseInt(del.getAttribute('data-del'), 10) || 0);
                    load();
                }
            });
            load();
        },

        // ---------------------------------------------------------------- kalkan
        shield: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">ANKA Kalkanı</h1>' +
                '<p class="anka-subtitle">Reklam ve izleyici engelleme (uBlock Origin + EasyList + AdGuard Türkçe).</p>' +
                '<div class="anka-card" id="hero"></div>' +
                '<div class="anka-section"><h2>İstatistikler</h2>' +
                '<div class="anka-card" style="padding:16px"><div class="anka-grid" id="stats"></div></div></div>' +
                '<div class="anka-section"><h2>Filtre listeleri</h2><div class="anka-card" id="lists"></div></div>' +
                '<div class="anka-section"><h2>Muaf siteler</h2><div class="anka-card" style="padding:14px">' +
                '<div class="anka-inline"><input class="anka-input" id="allow-input" placeholder="ornek.com">' +
                '<button class="anka-btn" id="allow-add">Ekle</button></div>' +
                '<div class="mt" id="allow-list"></div></div></div>' +
                '<div class="anka-section"><h2>Kendi filtrelerim</h2>' +
                '<div class="anka-card" style="padding:14px">' +
                '<textarea class="anka-textarea" id="user-filters" placeholder="||reklam.example.com^"></textarea>' +
                '<div class="spread mt"><span class="anka-hint">Her satıra bir kural.</span>' +
                '<button class="anka-btn primary" id="save-filters">Kaydet ve uygula</button></div></div></div>';

            var data = {};
            function render() {
                data = ctx.call('getShield') || {};
                var enabled = data.enabled !== false;
                document.getElementById('hero').innerHTML =
                    '<div class="shield-hero"><div class="emblem' + (enabled ? '' : ' off') + '">' +
                    ctx.icons.shield + '</div><div class="meta"><b>' +
                    (enabled ? 'Kalkan etkin' : 'Kalkan kapalı') + '</b><small>' +
                    ctx.esc(data.backend || 'Kotlin') + ' motoru · ' +
                    (data.loaded ? 'kurallar yüklü' : 'kurallar yükleniyor') + '</small></div>' +
                    '<label class="anka-switch"><input type="checkbox" id="shield-toggle"' +
                    (enabled ? ' checked' : '') + '><span></span></label></div>';
                document.getElementById('shield-toggle').addEventListener('change', function (event) {
                    ctx.call('setSetting', 'adblockEnabled', event.target.checked ? 'true' : 'false');
                    ctx.toast(event.target.checked ? 'Kalkan açıldı' : 'Kalkan kapatıldı');
                    ctx.call('refreshChrome');
                });

                var stats = [
                    { label: 'engellenen istek', value: data.blocked || 0 },
                    { label: 'ağ kuralı', value: data.networkRules || 0 },
                    { label: 'kozmetik alan', value: data.cosmeticDomains || 0 },
                    { label: 'genel kozmetik', value: data.genericCosmetic || 0 },
                    { label: 'izin verilen', value: data.allowed || 0 }
                ];
                document.getElementById('stats').innerHTML = stats.map(function (item) {
                    return '<div><div class="anka-stat"><b>' + item.value + '</b>' +
                        '<span>' + ctx.esc(item.label) + '</span></div></div>';
                }).join('');

                var lists = data.lists || [];
                document.getElementById('lists').innerHTML = lists.map(function (list) {
                    return '<div class="anka-row"><div class="anka-row-body">' +
                        '<div class="anka-row-title">' + ctx.esc(list.name) + ' <span class="anka-chip">' +
                        ctx.esc(list.category || 'liste') + '</span></div>' +
                        '<div class="anka-row-sub">' + ctx.esc(list.description || '') + '</div>' +
                        '<div class="anka-row-sub mono">' +
                        (data.listStats && data.listStats[list.id] ? data.listStats[list.id] + ' kural' : '') +
                        '</div></div><div class="anka-row-trailing">' +
                        '<label class="anka-switch"><input type="checkbox" data-list="' + ctx.esc(list.id) + '"' +
                        (list.enabled ? ' checked' : '') + '><span></span></label></div></div>';
                }).join('');

                var allow = data.allowlist || [];
                document.getElementById('allow-list').innerHTML = allow.length
                    ? allow.map(function (host) {
                        return '<span class="anka-chip" style="margin:3px">' + ctx.esc(host) +
                            ' <button class="anka-icon-btn" style="width:20px;height:20px" data-allow-del="' +
                            ctx.esc(host) + '">×</button></span>';
                    }).join('')
                    : '<span class="dim">Muaf site yok.</span>';
                document.getElementById('user-filters').value = data.userFilters || '';
            }

            document.getElementById('lists').addEventListener('change', function (event) {
                var input = event.target.closest('[data-list]');
                if (!input) return;
                ctx.call('setListEnabled', input.getAttribute('data-list'), input.checked);
                ctx.toast('Liste güncellendi, kurallar yeniden yükleniyor…');
            });
            document.getElementById('allow-add').addEventListener('click', function () {
                var host = document.getElementById('allow-input').value.trim();
                if (!host) return;
                ctx.call('addAllowlistEntry', host);
                document.getElementById('allow-input').value = '';
                render();
            });
            document.getElementById('allow-list').addEventListener('click', function (event) {
                var del = event.target.closest('[data-allow-del]');
                if (del) {
                    ctx.call('removeAllowlistEntry', del.getAttribute('data-allow-del'));
                    render();
                }
            });
            document.getElementById('save-filters').addEventListener('click', function () {
                ctx.call('setUserFilters', document.getElementById('user-filters').value);
                ctx.toast('Filtreler kaydedildi, motor yenileniyor…');
            });
            ctx.on('shieldReloaded', render);
            render();
        },

        // -------------------------------------------------------------- uzantılar
        extensions: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">Uzantılar</h1>' +
                '<p class="anka-subtitle">Chrome Web Mağazası uzantıları ve paket dosyaları desteklenir.</p>' +
                '<div class="anka-card" style="padding:14px">' +
                '<span class="anka-label">Chrome Web Mağazası\'ndan kur</span>' +
                '<div class="anka-inline"><input class="anka-input" id="store-input" ' +
                'placeholder="Uzantı kimliği veya mağaza bağlantısı">' +
                '<button class="anka-btn primary" id="store-install">Kur</button></div>' +
                '<div class="spread mt"><span class="anka-hint">Örnek: uBlock Origin — ' +
                '<span class="mono">cjpalhdlnbpafiamejdnhcphjbkeiagm</span></span>' +
                '<button class="anka-btn" id="file-install">Paket (.crx/.zip) yükle</button></div>' +
                '<div class="anka-hint" id="install-status"></div></div>' +
                '<div class="anka-section"><h2>Kurulu uzantılar</h2>' +
                '<div class="anka-card" id="list"></div></div>' +
                '<div class="anka-section"><h2>Geliştirici</h2><div class="anka-card">' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">' +
                'Geliştirici modu</div><div class="anka-row-sub">Paketlenmemiş klasörlerden yükleme ve ' +
                'hata ayıklama günlükleri</div></div><div class="anka-row-trailing">' +
                '<label class="anka-switch"><input type="checkbox" id="dev-mode"><span></span></label>' +
                '</div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">' +
                'Uzantı sistemi</div><div class="anka-row-sub">Kapatıldığında tüm uzantılar devre dışı kalır' +
                '</div></div><div class="anka-row-trailing">' +
                '<label class="anka-switch"><input type="checkbox" id="ext-enabled"><span></span></label>' +
                '</div></div></div></div>';

            var status = document.getElementById('install-status');
            function setStatus(text, kind) {
                status.textContent = text;
                status.className = 'anka-hint' + (kind === 'err' ? ' ' : '');
                if (kind === 'err') status.style.color = 'var(--anka-danger)';
                else status.style.color = '';
            }

            function render() {
                var payload = ctx.call('getExtensions') || {};
                var items = payload.items || [];
                document.getElementById('dev-mode').checked = !!payload.devMode;
                document.getElementById('ext-enabled').checked = payload.enabled !== false;
                var list = document.getElementById('list');
                if (!items.length) {
                    list.innerHTML = '<div class="anka-empty">' + ctx.icons.extension +
                        '<h3>Uzantı kurulu değil</h3><p>Mağaza bağlantısı ile kurulum yapabilirsiniz.</p></div>';
                    return;
                }
                list.innerHTML = items.map(function (ext) {
                    var icon = ext.icon
                        ? '<img src="/' + ctx.esc(ext.icon) + '" alt="">'
                        : ctx.esc((ext.name || '?').charAt(0).toUpperCase());
                    var badges = [];
                    if (ext.preinstalled) badges.push('<span class="anka-chip ok">hazır kurulu</span>');
                    if (ext.fromStore) badges.push('<span class="anka-chip">mağaza</span>');
                    if (ext.manifestVersion) badges.push('<span class="anka-chip">MV' + ext.manifestVersion + '</span>');
                    if (ext.contentScriptCount) badges.push('<span class="anka-chip">' +
                        ext.contentScriptCount + ' içerik betiği</span>');
                    if (ext.dnrRuleFiles && ext.dnrRuleFiles.length) badges.push('<span class="anka-chip">DNR</span>');
                    return '<div class="anka-row">' +
                        '<div class="ext-icon' + (ext.icon ? '' : ' fallback') + '">' + icon + '</div>' +
                        '<div class="anka-row-body"><div class="anka-row-title">' + ctx.esc(ext.name) +
                        ' <span class="dim">v' + ctx.esc(ext.version) + '</span></div>' +
                        '<div class="anka-row-sub">' + ctx.esc(ext.description || '') + '</div>' +
                        '<div class="mt">' + badges.join(' ') + '</div>' +
                        '<div class="anka-row-sub" data-status="' + ctx.esc(ext.id) + '"></div>' +
                        '</div><div class="anka-row-trailing">' +
                        (ext.hasPopup ? '<button class="anka-icon-btn" data-popup="' + ctx.esc(ext.id) +
                            '" title="Pencere">' + ctx.icons.extension + '</button>' : '') +
                        (ext.hasOptions ? '<button class="anka-icon-btn" data-options="' + ctx.esc(ext.id) +
                            '" title="Seçenekler">' + ctx.icons.settings + '</button>' : '') +
                        '<button class="anka-icon-btn" data-remove="' + ctx.esc(ext.id) +
                        '" title="Kaldır">' + ctx.icons.delete + '</button>' +
                        '<label class="anka-switch"><input type="checkbox" data-toggle="' + ctx.esc(ext.id) + '"' +
                        (ext.enabled ? ' checked' : '') + '><span></span></label></div></div>';
                }).join('');
                items.forEach(function (ext) {
                    var node = list.querySelector('[data-status="' + ext.id + '"]');
                    var runtime = ctx.call('getExtensionStatus', ext.id) || {};
                    if (!node) return;
                    var errors = runtime.errors || [];
                    node.innerHTML = (runtime.running ? '<span class="anka-chip ok">arka plan çalışıyor</span> ' : '') +
                        (errors.length ? '<span class="anka-chip err">' + errors.length +
                            ' günlük kaydı</span>' : '');
                });
            }

            document.getElementById('store-install').addEventListener('click', function () {
                var value = document.getElementById('store-input').value.trim();
                if (!value) return;
                setStatus('Mağazadan indiriliyor…');
                var result = ctx.call('installExtension', value);
                if (result && result.ok) {
                    setStatus('Kuruldu: ' + (result.name || value));
                    ctx.toast('Uzantı kuruldu');
                    render();
                } else {
                    setStatus((result && (result.error || result.message)) || 'Kurulum başarısız',
                        'err');
                }
            });
            document.getElementById('file-install').addEventListener('click', function () {
                ctx.call('pickExtensionFile');
                setStatus('Dosya seçimi bekleniyor…');
            });
            document.getElementById('list').addEventListener('change', function (event) {
                var toggle = event.target.closest('[data-toggle]');
                if (!toggle) return;
                ctx.call('setExtensionEnabled', toggle.getAttribute('data-toggle'), toggle.checked);
                ctx.toast(toggle.checked ? 'Uzantı etkinleştirildi' : 'Uzantı devre dışı');
            });
            document.getElementById('list').addEventListener('click', function (event) {
                var remove = event.target.closest('[data-remove]');
                if (remove) {
                    var id = remove.getAttribute('data-remove');
                    if (confirm('Uzantı kaldırılsın mı?')) {
                        var result = ctx.call('removeExtension', id);
                        if (result && result.preinstalled) {
                            ctx.toast('Hazır kurulu uzantı kaldırıldı');
                        }
                        render();
                    }
                    return;
                }
                var popup = event.target.closest('[data-popup]');
                if (popup) { ctx.call('openExtensionPopup', popup.getAttribute('data-popup')); return; }
                var options = event.target.closest('[data-options]');
                if (options) ctx.call('openExtensionOptions', options.getAttribute('data-options'));
            });
            document.getElementById('dev-mode').addEventListener('change', function (event) {
                ctx.call('setSetting', 'extensionDevMode', event.target.checked ? 'true' : 'false');
            });
            document.getElementById('ext-enabled').addEventListener('change', function (event) {
                ctx.call('setSetting', 'extensionsEnabled', event.target.checked ? 'true' : 'false');
                ctx.toast('Uzantı sistemi güncellendi');
            });
            ctx.on('extensionInstall', function () { render(); });
            render();
        },

        // ---------------------------------------------------------------- ayarlar
        settings: function (ctx) {
            var settings = ctx.call('getSettings') || {};
            var engines = (ctx.call('getEngines') || {}).engines || [];

            function toggleRow(id, title, sub, checked) {
                return '<div class="anka-row"><div class="anka-row-body">' +
                    '<div class="anka-row-title">' + ctx.esc(title) + '</div>' +
                    '<div class="anka-row-sub">' + ctx.esc(sub) + '</div></div>' +
                    '<div class="anka-row-trailing"><label class="anka-switch">' +
                    '<input type="checkbox" data-setting="' + id + '"' + (checked ? ' checked' : '') +
                    '><span></span></label></div></div>';
            }
            /**
             * Dokunulabilir seçim satırı: tıklanınca alt pencereden seçenek
             * listesi açılır (native <select> yerine tarayıcıya yakışan yol).
             */
            function selectRow(id, title, sub, options, current) {
                var currentLabel = (options.filter(function (option) {
                    return String(option.value) === String(current);
                })[0] || options[0] || {}).label || '';
                ctx.definePicker(id, {
                    title: title,
                    description: sub,
                    options: options,
                    current: current,
                    onPick: function (value, label) {
                        var result = ctx.call('setSetting', id, value);
                        if (result && result.ok === false) {
                            ctx.toast('Ayar kaydedilemedi');
                            return;
                        }
                        ctx.toast(label + ' seçildi');
                        ctx.fire('settingsChanged');
                    }
                });
                return '<div class="anka-row tappable" data-pick="' + id + '">' +
                    '<div class="anka-row-body">' +
                    '<div class="anka-row-title">' + ctx.esc(title) + '</div>' +
                    '<div class="anka-row-sub">' + ctx.esc(sub) + '</div></div>' +
                    '<div class="anka-row-trailing">' +
                    '<span class="anka-row-value">' + ctx.esc(currentLabel) + '</span>' +
                    '<span class="anka-row-chevron">' + ctx.icons.chevronRight + '</span>' +
                    '</div></div>';
            }
            function textRow(id, title, sub, value, placeholder) {
                return '<div class="anka-row"><div class="anka-row-body">' +
                    '<div class="anka-row-title">' + ctx.esc(title) + '</div>' +
                    '<div class="anka-row-sub">' + ctx.esc(sub) + '</div>' +
                    '<input class="anka-input mt" data-setting="' + id + '" value="' +
                    ctx.esc(value || '') + '" placeholder="' + ctx.esc(placeholder || '') + '"></div></div>';
            }

            ctx.main.innerHTML =
                '<h1 class="anka-title">Ayarlar</h1>' +
                '<p class="anka-subtitle">ANKA ' + ctx.esc(ctx.init.version || '') +
                ' · Chromium ' + ctx.esc(ctx.init.webViewVersion || 'WebView') + '</p>' +

                '<div class="anka-section"><h2>Arama</h2><div class="anka-card">' +
                selectRow('searchEngineId', 'Arama motoru', 'Adres çubuğuna yazılan sorgular burada aranır',
                    engines.map(function (engine) {
                        return { value: engine.id, label: engine.name };
                    }).concat([{ value: 'custom', label: 'Özel…' }]),
                    settings.searchEngineId) +
                textRow('customSearchUrl', 'Özel arama adresi', '%s yerine sorgu yazılır',
                    settings.customSearchUrl, 'https://ornek.com/?q=%s') +
                textRow('homepage', 'Ana sayfa', 'Yeni sekmelerde açılacak adres',
                    settings.homepage, 'anka://newtab') +
                toggleRow('searchSuggestions', 'Arama önerileri', 'Yazarken öneriler getirilir',
                    settings.searchSuggestions) +
                toggleRow('saveHistory', 'Geçmişi kaydet', 'Ziyaretler cihazda saklanır',
                    settings.saveHistory) +
                '</div></div>' +

                '<div class="anka-section"><h2>Görünüm</h2><div class="anka-card">' +
                selectRow('theme', 'Tema', 'Arayüz renkleri', [
                    { value: 'system', label: 'Sistem' },
                    { value: 'light', label: 'Açık' },
                    { value: 'dark', label: 'Koyu' },
                    { value: 'anka-phoenix', label: 'Anka Ateşi' },
                    { value: 'midnight', label: 'Gece Mavisi' }
                ], settings.theme) +
                selectRow('toolbarPosition', 'Araç çubuğu', 'Üstte veya altta',
                    [{ value: 'top', label: 'Üst' }, { value: 'bottom', label: 'Alt' }],
                    settings.toolbarPosition) +
                toggleRow('restoreTabs', 'Sekmeleri geri yükle', 'Kapanışta açık sekmeler hatırlanır',
                    settings.restoreTabs) +
                '</div></div>' +

                '<div class="anka-section"><h2>Gizlilik ve güvenlik</h2><div class="anka-card">' +
                toggleRow('adblockEnabled', 'ANKA Kalkanı', 'Reklam ve izleyici engelleme',
                    settings.adblockEnabled) +
                toggleRow('cosmeticFiltering', 'Kozmetik filtreleme', 'Reklam alanlarını gizle',
                    settings.cosmeticFiltering) +
                toggleRow('blockTrackersOnly', 'Yalnızca izleyiciler', 'Yalnızca izleme isteklerini engelle',
                    settings.blockTrackersOnly) +
                toggleRow('doNotTrack', 'Do Not Track', 'DNT: 1 başlığı gönderilir', settings.doNotTrack) +
                toggleRow('thirdPartyCookies', 'Üçüncü taraf çerezler', 'Siteler arası çerezleri kabul et',
                    settings.thirdPartyCookies) +
                textRow('downloadPath', 'İndirme klasörü', 'Dosyaların kaydedileceği konum',
                    settings.downloadPath, 'Download/ANKA') +
                '</div></div>' +

                '<div class="anka-section"><h2>Site içeriği</h2><div class="anka-card">' +
                toggleRow('javaScriptEnabled', 'JavaScript', 'Kapalı olduğunda birçok site çalışmaz',
                    settings.javaScriptEnabled) +
                toggleRow('imagesEnabled', 'Görseller', 'Görsel yükleme', settings.imagesEnabled) +
                toggleRow('mediaAutoPlay', 'Otomatik oynatma', 'Medya kendiliğinden başlasın',
                    settings.mediaAutoPlay) +
                toggleRow('extensionsEnabled', 'Uzantılar', 'Uzantı sistemini etkinleştir',
                    settings.extensionsEnabled) +
                toggleRow('extensionDevMode', 'Geliştirici modu', 'Paketlenmemiş uzantı yükleme',
                    settings.extensionDevMode) +
                '</div></div>' +

                '<div class="anka-section"><h2>Veriler</h2><div class="anka-card">' +
                '<div class="anka-row"><div class="anka-row-body">' +
                '<div class="anka-row-title">Tarama verilerini temizle</div>' +
                '<div class="anka-row-sub">Geçmiş ve indirme listesi silinir</div></div>' +
                '<div class="anka-row-trailing"><button class="anka-btn danger small" id="clear-data">' +
                'Temizle</button></div></div>' +
                '<div class="anka-row tappable" data-url="anka://shield"><div class="anka-row-body">' +
                '<div class="anka-row-title">ANKA Kalkanı ayarları</div>' +
                '<div class="anka-row-sub">Filtre listeleri, muaf siteler, özel kurallar</div></div>' +
                '<div class="anka-row-trailing">' + ctx.icons.shield + '</div></div>' +
                '<div class="anka-row tappable" data-url="anka://about"><div class="anka-row-body">' +
                '<div class="anka-row-title">ANKA Hakkında</div>' +
                '<div class="anka-row-sub">Sürüm, motor ve lisanslar</div></div>' +
                '<div class="anka-row-trailing">' + ctx.icons.info + '</div></div>' +
                '</div></div>';

            ctx.main.addEventListener('change', function (event) {
                var control = event.target.closest('[data-setting]');
                if (!control) return;
                var key = control.getAttribute('data-setting');
                var value = control.type === 'checkbox' ? (control.checked ? 'true' : 'false') : control.value;
                var result = ctx.call('setSetting', key, value);
                if (result && result.ok) {
                    ctx.toast('Ayar kaydedildi');
                    settings = ctx.call('getSettings') || settings;
                    // Tema/araç çubuğu ve kalkan değişiklikleri anında uygulanır.
                    if (key === 'theme' || key === 'toolbarPosition' ||
                        key === 'adblockEnabled' || key === 'cosmeticFiltering' ||
                        key === 'blockTrackersOnly') {
                        ctx.call('refreshChrome');
                    }
                }
            });
            document.getElementById('clear-data').addEventListener('click', function () {
                if (!confirm('Geçmiş ve indirme listesi temizlensin mi?')) return;
                ctx.call('clearHistory');
                ctx.call('clearDownloads');
                ctx.toast('Tarama verileri temizlendi');
            });
        },

        // ------------------------------------------------- uzantı mağazası (AMO)
        store: function (ctx) {
            ctx.main.innerHTML =
                '<h1 class="anka-title">Uzantı Mağazası</h1>' +
                '<p class="anka-subtitle">addons.mozilla.org (AMO) · Firefox uzantıları, ' +
                'Mozilla imzalı .xpi paketleri</p>' +

                '<div class="anka-card" style="padding:14px">' +
                '<div class="spread"><input class="anka-input" id="amo-q" ' +
                'placeholder="Uzantı ara: uBlock, Dark Reader, Bitwarden…">' +
                '<button class="anka-btn primary" id="amo-search">Ara</button></div>' +
                '<p class="anka-hint mt">Kurulum doğrudan AMO\'dan yapılır; paketler Mozilla ' +
                'tarafından imzalanır ve GeckoView uzantı motoruna verilir.</p></div>' +

                '<div class="anka-section"><h2 id="amo-heading">Öne çıkanlar</h2>' +
                '<div class="anka-card" id="amo-list" style="padding:8px">' +
                '<div class="anka-empty"><h3>Yükleniyor…</h3><p>AMO kataloğu getiriliyor</p>' +
                '</div></div></div>' +

                '<div class="anka-section"><h2>Bağlantı veya dosyayla kur</h2>' +
                '<div class="anka-card" style="padding:14px">' +
                '<div class="spread"><input class="anka-input" id="amo-url" ' +
                'placeholder="https://addons.mozilla.org/tr/firefox/addon/ublock-origin/">' +
                '<button class="anka-btn" id="amo-install-url">Kur</button></div>' +
                '<div class="spread mt">' +
                '<button class="anka-btn" id="amo-file">.xpi dosyasından kur</button>' +
                '<button class="anka-btn" data-url="anka://extensions">Kurulu uzantılar</button>' +
                '</div></div></div>';

            var list = document.getElementById('amo-list');

            function render(items) {
                if (!items || !items.length) {
                    list.innerHTML = '<div class="anka-empty"><h3>Sonuç yok</h3>' +
                        '<p>Başka bir arama deneyin.</p></div>';
                    return;
                }
                list.innerHTML = items.map(function (item) {
                    var rating = item.rating ? Number(item.rating).toFixed(1) + ' ★' : 'yeni';
                    var users = item.users ? (item.users >= 1000
                        ? Math.round(item.users / 1000) + 'B kullanıcı'
                        : item.users + ' kullanıcı') : '';
                    return '<div class="anka-row">' +
                        '<div class="ext-icon' + (item.icon ? '' : ' fallback') + '">' +
                        (item.icon ? '<img src="' + ctx.esc(item.icon) + '" alt="">'
                                   : ctx.esc((item.name || '?').charAt(0))) + '</div>' +
                        '<div class="anka-row-body">' +
                        '<div class="anka-row-title">' + ctx.esc(item.name || item.slug) + '</div>' +
                        '<div class="anka-row-sub">' + ctx.esc(item.author || 'Mozilla eklentisi') +
                        (item.version ? ' · v' + ctx.esc(item.version) : '') +
                        (users ? ' · ' + users : '') + ' · ' + rating + '</div>' +
                        '<div class="anka-row-sub">' +
                        ctx.esc(String(item.summary || '').slice(0, 150)) + '</div></div>' +
                        '<div class="anka-row-trailing"><button class="anka-btn primary small" ' +
                        'data-amo-install="' + ctx.esc(item.slug) + '">Kur</button></div></div>';
                }).join('');
            }

            function load(op, args, heading) {
                document.getElementById('amo-heading').textContent = heading;
                list.innerHTML = '<div class="anka-empty"><h3>Yükleniyor…</h3></div>';
                fetch('/api/op?op=' + encodeURIComponent(op), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify(args || {})
                }).then(function (response) { return response.json(); })
                  .then(function (data) {
                      if (data && data.error) {
                          list.innerHTML = '<div class="anka-empty"><h3>Alınamadı</h3><p>' +
                              ctx.esc(data.error) + '</p><p class="anka-hint">İnternet ' +
                              'bağlantısını kontrol edin.</p></div>';
                          return;
                      }
                      render((data && data.items) || []);
                  })
                  .catch(function (error) {
                      list.innerHTML = '<div class="anka-empty"><h3>Bağlantı hatası</h3><p>' +
                          ctx.esc(error.message) + '</p></div>';
                  });
            }

            document.getElementById('amo-search').addEventListener('click', function () {
                var query = document.getElementById('amo-q').value.trim();
                if (!query) return;
                load('amoSearch', { query: query }, '“' + query + '” için sonuçlar');
            });
            document.getElementById('amo-q').addEventListener('keydown', function (event) {
                if (event.key === 'Enter') document.getElementById('amo-search').click();
            });
            document.getElementById('amo-install-url').addEventListener('click', function () {
                var value = document.getElementById('amo-url').value.trim();
                if (!value) return;
                ctx.call('installExtension', value);
                ctx.toast('Kuruluyor…');
            });
            document.getElementById('amo-file').addEventListener('click', function () {
                ctx.call('pickExtensionFile');
                ctx.toast('.xpi dosyası seçin');
            });
            list.addEventListener('click', function (event) {
                var button = event.target.closest('[data-amo-install]');
                if (!button) return;
                var slug = button.getAttribute('data-amo-install');
                ctx.call('installExtension',
                    'https://addons.mozilla.org/tr/firefox/addon/' + slug + '/');
                ctx.toast(slug + ' kuruluyor…');
                button.textContent = 'Kuruluyor…';
                button.disabled = true;
            });

            load('amoFeatured', { limit: 24 }, 'Öne çıkanlar');
        },

        // -------------------------------------------------------------- hakkında
        about: function (ctx) {
            var about = ctx.call('getAbout') || {};
            var shield = about.shield || {};
            var licenses = about.licenses || [];
            ctx.main.innerHTML =
                '<div class="center" style="margin:18px 0 22px">' +
                '<div style="width:84px;margin:0 auto">' + ctx.phoenix + '</div>' +
                '<h1 class="anka-title">ANKA Browser</h1>' +
                '<p class="anka-subtitle">Sürüm ' + ctx.esc(about.version || '') +
                ' (' + ctx.esc(String(about.versionCode || '')) + ') · ' +
                ctx.esc(about.buildDate || '') + '</p></div>' +
                '<div class="anka-card">' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">Tarayıcı motoru' +
                '</div><div class="anka-row-sub">' + ctx.esc(about.engine || 'Android System WebView') +
                '</div></div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">Yerel filtre motoru' +
                '</div><div class="anka-row-sub">' + ctx.esc(about.nativeBackend || '-') +
                ' (' + (about.nativeAvailable ? 'C/C++ etkin' : 'Kotlin yedeği') + ')</div></div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">ANKA Kalkanı' +
                '</div><div class="anka-row-sub">' + (shield.blocked || 0) + ' istek engellendi · ' +
                (shield.networkRules || 0) + ' kural</div></div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">uBlock Origin' +
                '</div><div class="anka-row-sub">' + (about.ublockInstalled
                    ? 'v' + ctx.esc(about.ublockVersion) + ' kurulu (hazır gelir)'
                    : 'kurulu değil') + '</div></div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">Paket' +
                '</div><div class="anka-row-sub mono">' + ctx.esc(about.package || '') + '</div></div></div>' +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">Cihaz' +
                '</div><div class="anka-row-sub">' + ctx.esc(ctx.init.device || '') + ' · Android API ' +
                ctx.esc(String(ctx.init.apiLevel || '')) + '</div></div></div>' +
                '</div>' +
                '<div class="anka-section mt"><h2>Bileşenler ve lisanslar</h2><div class="anka-card">' +
                licenses.map(function (item) {
                    return '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">' +
                        ctx.esc(item.name) + '</div><div class="anka-row-sub mono">' +
                        ctx.esc(item.license) + '</div></div></div>';
                }).join('') +
                '<div class="anka-row"><div class="anka-row-body"><div class="anka-row-title">Kotlin / Java / C / C++' +
                '</div><div class="anka-row-sub mono">Apache-2.0 · GPL-3.0</div></div></div>' +
                '</div></div>' +
                '<p class="anka-hint center mt">ANKA, Chromium tabanlı Android System WebView üzerinde çalışır. ' +
                'Bu tarayıcı bir simülasyon değildir; tüm veriler gerçek WebView ve yerel veri katmanından gelir.</p>';
        },

        // ----------------------------------------------------------- hata sayfası
        error: function (ctx) {
            var params = new URLSearchParams(location.search);
            var url = params.get('url') || '';
            var code = params.get('code') || '';
            var description = params.get('desc') || 'Sayfaya ulaşılamadı.';
            var isCert = params.get('cert') === '1';
            var isBlocked = params.get('blocked') === '1';
            document.body.setAttribute('data-shell', 'none');
            ctx.main.innerHTML =
                '<div class="err-wrap"><div><div class="icon">' + ctx.icons.warning + '</div>' +
                '<h1>' + (isBlocked ? 'ANKA Kalkanı bu siteyi engelledi'
                    : (isCert ? 'Güvenlik uyarısı' : 'Sayfa yüklenemedi')) + '</h1>' +
                '<p>' + ctx.esc(isBlocked
                    ? 'Bu alan adı reklam/izleyici listesinde. Devam edersen site muaf listesine eklenir.'
                    : description) + '</p>' +
                (url ? '<code>' + ctx.esc(url) + '</code>' : '') +
                (code ? '<p class="dim mono">Hata kodu: ' + ctx.esc(code) + '</p>' : '') +
                '<div class="err-actions">' +
                (isBlocked
                    ? '<button class="anka-btn primary" id="continue-to">Devam et</button>'
                    : '<button class="anka-btn primary" id="retry">Yeniden dene</button>') +
                (url ? '<button class="anka-btn" id="open-new">Yeni sekmede aç</button>' : '') +
                '</div></div></div>';
            var retryButton = document.getElementById('retry');
            if (retryButton) retryButton.addEventListener('click', function () {
                if (window.AnkaInternal && window.AnkaInternal.openUrl) {
                    window.AnkaInternal.openUrl(url);
                } else {
                    location.reload();
                }
            });
            var continueButton = document.getElementById('continue-to');
            if (continueButton) continueButton.addEventListener('click', function () {
                if (window.AnkaInternal && window.AnkaInternal.continueTo) {
                    window.AnkaInternal.continueTo(url);
                } else if (window.AnkaInternal && window.AnkaInternal.openUrl) {
                    window.AnkaInternal.openUrl(url);
                }
            });
            var openNew = document.getElementById('open-new');
            if (openNew) {
                openNew.addEventListener('click', function () {
                    if (window.AnkaInternal && window.AnkaInternal.openInNewTab) {
                        window.AnkaInternal.openInNewTab(url);
                    }
                });
            }
        }
    };

    function boot() {
        var page = document.body.getAttribute('data-page') || 'newtab';
        window.ANKA.start(PAGES[page] || null);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', boot);
    } else {
        boot();
    }
})();
