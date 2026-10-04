/*
 * ANKA Browser — iç sayfa çalışma zamanı (JavaScript)
 *
 * İç sayfalar (anka://newtab, anka://settings, anka://extensions …) bu betiği
 * kullanarak yerel köprüye (window.AnkaInternal) erişir. Köprü Android
 * tarafındaki AnkaJsBridge sınıfıdır; her yöntem JSON dizesi döndürür.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function (global) {
    'use strict';

    var BRIDGE_NAME = 'AnkaInternal';
    var listeners = {};
    var initData = null;

    // ------------------------------------------------------------------ köprü

    function hasBridge() {
        return typeof global[BRIDGE_NAME] === 'object' && global[BRIDGE_NAME] !== null;
    }

    /**
     * Köprü yöntemini çağırır ve JSON yanıtını nesneye çevirir.
     * Köprü yoksa (masaüstü önizleme) null döner.
     */
    function call(method) {
        var args = Array.prototype.slice.call(arguments, 1);
        if (!hasBridge() || typeof global[BRIDGE_NAME][method] !== 'function') {
            console.warn('[ANKA] köprü yok: ' + method);
            return null;
        }
        try {
            var raw = global[BRIDGE_NAME][method].apply(global[BRIDGE_NAME], args);
            if (raw === null || raw === undefined) return null;
            if (typeof raw === 'object') return raw;
            if (raw === '') return null;
            return JSON.parse(raw);
        } catch (e) {
            console.error('[ANKA] köprü hatası (' + method + '): ' + e.message);
            return null;
        }
    }

    // -------------------------------------------------------------- yardımcılar

    function esc(text) {
        return String(text === null || text === undefined ? '' : text)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function hostOf(url) {
        try {
            return new URL(url).hostname.replace(/^www\./, '');
        } catch (e) {
            return String(url || '').replace(/^[a-z]+:\/\//, '').split('/')[0].replace(/^www\./, '');
        }
    }

    function colorFor(text) {
        var palette = ['#4285F4', '#EA4335', '#FBBC04', '#34A853', '#9C27B0', '#00ACC1', '#FF6D00'];
        var hash = 0;
        var value = String(text || 'A');
        for (var i = 0; i < value.length; i++) hash = (hash * 31 + value.charCodeAt(i)) | 0;
        return palette[Math.abs(hash) % palette.length];
    }

    function initials(text) {
        var host = hostOf(text);
        return (host.charAt(0) || 'A').toUpperCase();
    }

    function formatDate(ms) {
        var value = Number(ms);
        if (!value) return '';
        var date = new Date(value);
        return date.toLocaleDateString('tr-TR', { day: '2-digit', month: 'short', year: 'numeric' });
    }

    function toast(message, duration) {
        var node = document.getElementById('anka-toast');
        if (!node) {
            node = document.createElement('div');
            node.id = 'anka-toast';
            node.className = 'anka-toast';
            document.body.appendChild(node);
        }
        node.textContent = message;
        node.classList.add('show');
        clearTimeout(node._timer);
        node._timer = setTimeout(function () { node.classList.remove('show'); }, duration || 2200);
    }

    // ------------------------------------------------------------------ tema

    function applyTheme(init) {
        if (!init) return;
        var root = document.documentElement;
        if (init.themeVars) {
            var vars = String(init.themeVars).split(';');
            for (var i = 0; i < vars.length; i++) {
                var pair = vars[i].split(':');
                if (pair.length === 2 && pair[0].indexOf('--') === 0) {
                    root.style.setProperty(pair[0].trim(), pair[1].trim());
                }
            }
        }
        root.setAttribute('data-scheme', init.darkMode ? 'dark' : 'light');
        if (init.theme) root.setAttribute('data-theme', init.theme);
    }

    // ------------------------------------------------------------------ logo

    var PHOENIX_SVG =
        '<svg viewBox="0 0 64 64" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">' +
        '<defs><linearGradient id="ankaWingL" x1="0" y1="1" x2="1" y2="0">' +
        '<stop offset="0" stop-color="#D93025"/><stop offset="1" stop-color="#F29900"/>' +
        '</linearGradient><linearGradient id="ankaWingR" x1="0" y1="0" x2="1" y2="1">' +
        '<stop offset="0" stop-color="#EA4335"/><stop offset="1" stop-color="#FF6D00"/>' +
        '</linearGradient></defs>' +
        '<path fill="url(#ankaWingL)" d="M32 46C24 44 14 36 12 24c6 3 12 4 18 1-8-4-14-11-12-17 6 8 12 14 16 18z"/>' +
        '<path fill="url(#ankaWingR)" d="M32 46C40 44 50 36 52 24c-6 3-12 4-18 1 8-4 14-11 12-17-6 8-12 14-16 18z"/>' +
        '<path fill="#FFE082" d="M32 8c-2 5-1 9 0 12 1-3 2-7 0-12z"/>' +
        '<circle cx="32" cy="18.5" r="3.5" fill="#FFE082"/>' +
        '<path fill="url(#ankaWingL)" d="M32 44c-2 4-5 10-10 13 6-3 9-6 10-9 1 3 4 6 10 9-5-3-8-9-10-13z"/>' +
        '</svg>';

    var ICONS = {
        search: '<svg viewBox="0 0 24 24"><path d="M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0A4.5 4.5 0 1 1 14 9.5 4.5 4.5 0 0 1 9.5 14z"/></svg>',
        close: '<svg viewBox="0 0 24 24"><path d="M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"/></svg>',
        delete: '<svg viewBox="0 0 24 24"><path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"/></svg>',
        star: '<svg viewBox="0 0 24 24"><path d="m12 17.27 6.18 3.73-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"/></svg>',
        history: '<svg viewBox="0 0 24 24"><path d="M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6a7 7 0 1 1 7 7 6.94 6.94 0 0 1-4.94-2.06l-1.42 1.42A8.94 8.94 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z"/></svg>',
        download: '<svg viewBox="0 0 24 24"><path d="M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z"/></svg>',
        shield: '<svg viewBox="0 0 24 24"><path d="M12 1 3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm0 10.99h7c-.53 4.12-3.28 7.79-7 8.94V12H5V6.3l7-3.11v8.8z"/></svg>',
        extension: '<svg viewBox="0 0 24 24"><path d="M20.5 11H19V7a2 2 0 0 0-2-2h-4V3.5a2.5 2.5 0 0 0-5 0V5H4a2 2 0 0 0-2 2v3.8h1.5a2.7 2.7 0 0 1 0 5.4H2V20a2 2 0 0 0 2 2h3.8v-1.5a2.8 2.8 0 0 1 5.6 0V22h4a2 2 0 0 0 2-2v-4h1.5a2.5 2.5 0 0 0 0-5z"/></svg>',
        settings: '<svg viewBox="0 0 24 24"><path d="M19.14 12.94a7.07 7.07 0 0 0 0-1.88l2.03-1.58a.5.5 0 0 0 .12-.61l-1.92-3.32a.5.5 0 0 0-.59-.22l-2.39.96a7.03 7.03 0 0 0-1.62-.94L14.4 2.81a.5.5 0 0 0-.48-.41h-3.84a.5.5 0 0 0-.47.41l-.36 2.54a7.03 7.03 0 0 0-1.62.94l-2.39-.96a.5.5 0 0 0-.59.22L2.74 8.87a.5.5 0 0 0 .12.61l2.03 1.58a7.07 7.07 0 0 0 0 1.88l-2.03 1.58a.5.5 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96a7.03 7.03 0 0 0 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54a7.03 7.03 0 0 0 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.5.5 0 0 0-.12-.61l-2.03-1.58zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z"/></svg>',
        globe: '<svg viewBox="0 0 24 24"><path d="M11.99 2A10 10 0 1 0 22 12 10 10 0 0 0 11.99 2zM18.92 8h-2.95a15.65 15.65 0 0 0-1.38-3.56A8.03 8.03 0 0 1 18.92 8zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82A13.3 13.3 0 0 1 12 4.04zM4.26 14A7.8 7.8 0 0 1 4 12a7.8 7.8 0 0 1 .26-2h3.38a15.6 15.6 0 0 0 0 4H4.26zM6.08 16h2.95a15.5 15.5 0 0 0 1.38 3.56A8.03 8.03 0 0 1 6.08 16zM9.03 8H6.08a8.03 8.03 0 0 1 4.33-3.56A15.65 15.65 0 0 0 9.03 8zM12 19.96A13.3 13.3 0 0 1 10.09 16h3.82A13.3 13.3 0 0 1 12 19.96zM14.34 14H9.66a13.9 13.9 0 0 1 0-4h4.68a13.9 13.9 0 0 1 0 4zM14.59 19.56A15.5 15.5 0 0 0 15.97 16h2.95a8.03 8.03 0 0 1-4.33 3.56zM16.36 14a15.6 15.6 0 0 0 0-4h3.38A7.8 7.8 0 0 1 20 12a7.8 7.8 0 0 1-.26 2h-3.38z"/></svg>',
        info: '<svg viewBox="0 0 24 24"><path d="M12 2a10 10 0 1 0 10 10A10 10 0 0 0 12 2zm1 15h-2v-6h2zm0-8h-2V7h2z"/></svg>',
        warning: '<svg viewBox="0 0 24 24"><path d="M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z"/></svg>',
        plus: '<svg viewBox="0 0 24 24"><path d="M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"/></svg>',
        open: '<svg viewBox="0 0 24 24"><path d="M19 19H5V5h7V3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z"/></svg>',
        bookmark: '<svg viewBox="0 0 24 24"><path d="M19 18l2 1V3a2 2 0 0 0-2-2H8.99A2 2 0 0 0 7 3h10a2 2 0 0 1 2 2v13zM15 5H5a2 2 0 0 0-2 2v16l7-3 7 3V7a2 2 0 0 0-2-2z"/></svg>'
    };

    // ------------------------------------------------------------------- kabuk

    var NAV = [
        { id: 'newtab', label: 'Yeni sekme', url: 'anka://newtab' },
        { id: 'history', label: 'Geçmiş', url: 'anka://history' },
        { id: 'bookmarks', label: 'Yer imleri', url: 'anka://bookmarks' },
        { id: 'downloads', label: 'İndirilenler', url: 'anka://downloads' },
        { id: 'shield', label: 'Kalkan', url: 'anka://shield' },
        { id: 'extensions', label: 'Uzantılar', url: 'anka://extensions' },
        { id: 'settings', label: 'Ayarlar', url: 'anka://settings' }
    ];

    function buildShell(page) {
        var root = document.getElementById('anka-root');
        if (!root) return null;
        var tabs = NAV.map(function (item) {
            var cls = 'anka-tab' + (item.id === page ? ' active' : '');
            return '<button class="' + cls + '" data-url="' + item.url + '">' +
                esc(item.label) + '</button>';
        }).join('');
        root.innerHTML =
            '<div class="anka-shell">' +
            '<header class="anka-header">' +
            '<div class="anka-brand">' + PHOENIX_SVG + '<span>ANKA</span></div>' +
            '<nav class="anka-tabs">' + tabs + '</nav>' +
            '<button class="anka-icon-btn" data-url="anka://settings" title="Ayarlar">' + ICONS.settings + '</button>' +
            '</header>' +
            '<main class="anka-main" id="anka-main"></main>' +
            '</div>';
        root.addEventListener('click', function (event) {
            var target = event.target.closest('[data-url]');
            if (!target) return;
            var url = target.getAttribute('data-url');
            if (url) call('openUrl', url);
        });
        return document.getElementById('anka-main');
    }

    // ------------------------------------------------------------------ başlat

    function start(controller) {
        initData = call('getInit') || {};
        applyTheme(initData);
        var page = document.body.getAttribute('data-page') || 'newtab';
        var main = null;
        if (document.body.getAttribute('data-shell') !== 'none') {
            main = buildShell(page);
        } else {
            main = document.getElementById('anka-main') || document.body;
        }
        var ctx = {
            main: main,
            init: initData,
            call: call,
            esc: esc,
            host: hostOf,
            color: colorFor,
            initials: initials,
            date: formatDate,
            toast: toast,
            icons: ICONS,
            phoenix: PHOENIX_SVG,
            on: function (event, handler) {
                (listeners[event] = listeners[event] || []).push(handler);
            },
            fire: function (event, payload) {
                (listeners[event] || []).forEach(function (handler) {
                    try { handler(payload); } catch (e) { console.error(e); }
                });
            }
        };
        global.ANKA.ctx = ctx;
        try {
            if (typeof controller === 'function') controller(ctx);
        } catch (e) {
            console.error('[ANKA] sayfa denetleyicisi hata verdi: ' + e.message);
            if (main) {
                main.insertAdjacentHTML('beforeend',
                    '<div class="anka-empty"><h3>Sayfa yüklenemedi</h3><p>' + esc(e.message) + '</p></div>');
            }
        }
        // Ayarlar değişince sayfayı tazele
        ctx.on('settingsChanged', function () {
            initData = call('getInit') || initData;
            applyTheme(initData);
        });
    }

    // Köprüden gelen olaylar (AnkaJsBridge.emitEvent)
    global.AnkaInternalEvent = function (event, payloadJson) {
        var payload = null;
        try {
            payload = typeof payloadJson === 'string' ? JSON.parse(payloadJson) : payloadJson;
        } catch (e) { /* yok say */ }
        if (listeners[event]) {
            listeners[event].forEach(function (handler) {
                try { handler(payload); } catch (e) { console.error(e); }
            });
        }
        global.dispatchEvent(new CustomEvent('anka:' + event, { detail: payload }));
    };

    global.ANKA = {
        call: call,
        start: start,
        esc: esc,
        host: hostOf,
        toast: toast,
        icons: ICONS,
        phoenix: PHOENIX_SVG,
        hasBridge: hasBridge,
        get init() { return initData; }
    };
})(window);
