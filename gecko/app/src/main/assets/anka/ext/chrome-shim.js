/*
 * ANKA Browser — chrome.* API shim (uzantı arka plan / popup / seçenekler)
 *
 * Uzantı sayfalarına gerçek bir chrome.* nesnesi sağlar. Çağrılar
 * window.AnkaExtBg (arka plan) veya window.AnkaExtPage (içerik betiği)
 * köprüsüne JSON olarak iletilir; yanıtlar ya doğrudan ya da
 * window.__ankaExtCallback(id, hata, sonuç) ile asenkron döner.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function (global) {
    'use strict';

    var EXT_ID = global.__ANKA_EXT_ID__ || '';
    var BG = global.AnkaExtBg || null;
    var PG = global.AnkaExtPage || null;
    var nextId = 1;
    var waiting = {};
    var messageListeners = [];
    var eventListeners = {};
    var lastError = null;

    // ------------------------------------------------------------------ taşıma

    function parse(raw) {
        if (raw === null || raw === undefined) return null;
        if (typeof raw === 'object') return raw;
        if (raw === '') return null;
        try { return JSON.parse(raw); } catch (e) { return { error: 'geçersiz yanıt: ' + e }; }
    }

    function rawCall(request) {
        try {
            if (BG && typeof BG.call === 'function') return parse(BG.call(JSON.stringify(request)));
            if (PG && typeof PG.pageCall === 'function') {
                return parse(PG.pageCall(EXT_ID, JSON.stringify(request)));
            }
        } catch (e) {
            return { error: String(e && e.message ? e.message : e) };
        }
        return { error: 'ANKA uzantı köprüsü bulunamadı' };
    }

    function fireEvent(name, payload) {
        (eventListeners[name] || []).forEach(function (entry) {
            try { entry(payload); } catch (e) { console.error('[ANKA shim] ' + name + ': ' + e); }
        });
    }

    /**
     * Köprü çağrısı. cb(null, değer) veya cb(hata) ile sonuçlanır.
     * Chromium'da olduğu gibi chrome.runtime.lastError da ayarlanır.
     */
    function call(api, method, args, cb) {
        var id = nextId++;
        var request = { id: id, api: api, method: method, args: args || [], extId: EXT_ID };
        var response = rawCall(request);
        if (response && response.pending) {
            waiting[id] = cb;
            return { id: id, pending: true };
        }
        if (response && response.ok) {
            lastError = null;
            if (cb) cb(response.value);
            return { value: response.value, ok: true };
        }
        var message = response && response.error ? response.error : 'bilinmeyen hata';
        lastError = { message: message };
        console.warn('[ANKA shim] ' + api + '.' + method + ': ' + message);
        if (cb) cb(undefined);
        return { error: message };
    }

    /** Promise döndüren çağrı (MV3 biçimi). */
    function callPromise(api, method, args) {
        return new Promise(function (resolve, reject) {
            var result = call(api, method, args, function (value) { resolve(value); });
            if (result && result.error) reject(new Error(result.error));
        });
    }

    // Köprüden gelen asenkron yanıt
    global.__ankaExtCallback = function (callbackId, error, result, isLast) {
        var cb = waiting[callbackId];
        if (error) {
            lastError = { message: String(error) };
            if (cb) cb(undefined, undefined, error);
        } else if (cb) {
            lastError = null;
            cb(result);
        }
        if (isLast !== false) delete waiting[callbackId];
        if (isLast === false && cb === undefined) delete waiting[callbackId];
    };

    // Arka plandan gelen mesaj (içerik betiği ve uzantı sayfaları)
    global.__ankaExtMessage = function (messageJson, senderJson, callbackId, kind) {
        var message = messageJson;
        try { message = JSON.parse(messageJson); } catch (e) { /* dize olarak kullan */ }
        var sender = {};
        try { sender = typeof senderJson === 'string' ? JSON.parse(senderJson) : senderJson; }
        catch (e) { sender = {}; }
        sender.id = EXT_ID;
        var responded = false;
        var sendResponse = function (response) {
            if (responded) return;
            responded = true;
            var payload = response === undefined ? null : response;
            try {
                if (kind === 'content' && PG && typeof PG.respond === 'function') {
                    PG.respond(JSON.stringify(payload), callbackId);
                } else if (BG && typeof BG.respond === 'function') {
                    BG.respond(JSON.stringify(payload), callbackId);
                }
            } catch (e) {
                console.error('[ANKA shim] sendResponse: ' + e);
            }
        };
        for (var i = 0; i < messageListeners.length; i++) {
            try {
                var keepAlive = messageListeners[i](message, sender, sendResponse);
                if (keepAlive === true) return; // yanıt asenkron
            } catch (e) {
                console.error('[ANKA shim] onMessage işleyicisi: ' + e);
            }
        }
    };

    // Uzantı olayları (chrome.tabs.onUpdated vb.)
    global.__ankaExtEvent = function (event, payload) {
        fireEvent(event, payload);
    };

    function onEvent(name, handler) {
        (eventListeners[name] = eventListeners[name] || []).push(handler);
    }

    console.info('[ANKA shim] chrome.* hazır — uzantı ' + EXT_ID +
        (BG ? ' (arka plan bağlamı)' : PG ? ' (içerik betiği bağlamı)' : ' (köprü yok!)'));

    // ------------------------------------------------------------------ runtime

    var runtime = {
        id: EXT_ID,
        get lastError() { return lastError; },
        getManifest: function () {
            if (global.__ANKA_EXT_INFO__) {
                var info = global.__ANKA_EXT_INFO__;
                var manifest = info.manifest || {};
                manifest.name = info.name;
                manifest.version = info.version;
                return manifest;
            }
            var value = null;
            call('runtime', 'getManifest', [], function (result) { value = result; });
            return value || { name: 'ANKA uzantısı', version: '0' };
        },
        getURL: function (path) {
            var clean = String(path === undefined ? '' : path).replace(/^\//, '');
            if (global.__ANKA_SHIM_BASE__) return global.__ANKA_SHIM_BASE__ + clean;
            var base = null;
            call('runtime', 'getURL', [clean], function (result) { base = result; });
            return base || clean;
        },
        getPlatformInfo: function (cb) {
            var result = call('runtime', 'getPlatformInfo', [], cb);
            return result && result.value ? result.value : { os: 'android', arch: 'arm64' };
        },
        sendMessage: function () {
            var args = Array.prototype.slice.call(arguments);
            var cb = typeof args[args.length - 1] === 'function' ? args.pop() : null;
            var message = args.length > 1 ? args : args[0];
            var promise = null;
            if (cb) {
                var response = call('runtime', 'sendMessage', [message], cb);
                if (response && response.error) { if (cb) cb(undefined); }
                return;
            }
            promise = callPromise('runtime', 'sendMessage', [message]);
            return promise;
        },
        connect: function () {
            console.warn('[ANKA shim] chrome.runtime.connect desteklenmiyor');
            return {
                postMessage: function () { },
                disconnect: function () { },
                onMessage: { addListener: function () { } },
                onDisconnect: { addListener: function () { } }
            };
        },
        openOptionsPage: function (cb) { return call('runtime', 'openOptionsPage', [], cb); },
        reload: function () { return call('runtime', 'reload', []); },
        setUninstallURL: function (url, cb) { return call('runtime', 'setUninstallURL', [url], cb); },
        getBackgroundPage: function (cb) { return call('runtime', 'getBackgroundPage', [], cb); },
        onMessage: {
            addListener: function (handler) { messageListeners.push(handler); },
            removeListener: function (handler) {
                var index = messageListeners.indexOf(handler);
                if (index >= 0) messageListeners.splice(index, 1);
            },
            hasListener: function (handler) { return messageListeners.indexOf(handler) >= 0; }
        },
        onInstalled: { addListener: function (h) { onEvent('runtime.onInstalled', h); } },
        onStartup: { addListener: function (h) { onEvent('runtime.onStartup', h); } },
        onConnect: { addListener: function () { } },
        onSuspend: { addListener: function () { } }
    };

    // ------------------------------------------------------------------ storage

    function makeStorageArea(area) {
        var changed = { addListener: function (h) { onEvent('storage.onChanged.' + area, h); } };
        return {
            get: function (keys, cb) {
                if (typeof keys === 'function') { cb = keys; keys = null; }
                if (cb) { call('storage', 'get', [keys], cb); return; }
                return callPromise('storage', 'get', [keys]);
            },
            set: function (items, cb) {
                if (cb) { call('storage', 'set', [items], cb); return; }
                return callPromise('storage', 'set', [items]);
            },
            remove: function (keys, cb) {
                if (cb) { call('storage', 'remove', [keys], cb); return; }
                return callPromise('storage', 'remove', [keys]);
            },
            clear: function (cb) {
                if (cb) { call('storage', 'clear', [], cb); return; }
                return callPromise('storage', 'clear', []);
            },
            getBytesInUse: function (keys, cb) {
                if (typeof keys === 'function') cb = keys;
                var value = 0;
                call('storage', 'get', [null], function (result) {
                    value = JSON.stringify(result || {}).length;
                    if (cb) cb(value);
                });
                return value;
            },
            onChanged: changed,
            QUOTA_BYTES: area === 'sync' ? 102400 : 5242880
        };
    }

    // ------------------------------------------------------------------ tabs

    var tabs = {
        query: function (info, cb) {
            if (typeof info === 'function') { cb = info; info = {}; }
            var result = call('tabs', 'query', [info || {}], function (value) {
                if (cb) cb(value || []);
            });
            return result && result.value ? result.value : [];
        },
        getCurrent: function (cb) {
            var result = call('tabs', 'getCurrent', [], function (value) { if (cb) cb(value); });
            return result ? result.value : null;
        },
        get: function (tabId, cb) {
            var found = null;
            call('tabs', 'query', [{}], function (list) {
                (list || []).forEach(function (tab) { if (String(tab.id) === String(tabId)) found = tab; });
                if (cb) cb(found);
            });
            return found;
        },
        create: function (props, cb) {
            var options = typeof props === 'object' && props !== null ? props : {};
            var result = call('tabs', 'create', [options], function (value) { if (cb) cb(value); });
            return result ? result.value : null;
        },
        update: function (tabId, props, cb) {
            var result = call('tabs', 'update', [tabId, props || {}], function (value) {
                if (cb) cb(value);
            });
            return result ? result.value : null;
        },
        remove: function (tabId, cb) {
            if (cb) { call('tabs', 'remove', [tabId], cb); return; }
            return callPromise('tabs', 'remove', [tabId]);
        },
        reload: function (tabId, cb) { return call('tabs', 'reload', [tabId], cb); },
        sendMessage: function (tabId, message, options, cb) {
            if (typeof options === 'function') { cb = options; }
            call('tabs', 'sendMessage', [tabId, message], cb);
        },
        executeScript: function (tabId, details, cb) {
            if (typeof tabId === 'object') { cb = details; details = tabId; tabId = null; }
            var target = details || {};
            if (tabId !== null && tabId !== undefined && !target.target) target.target = { tabId: tabId };
            call('scripting', 'executeScript', [target], cb);
        },
        onUpdated: { addListener: function (h) { onEvent('tabs.onUpdated', h); } },
        onCreated: { addListener: function (h) { onEvent('tabs.onCreated', h); } },
        onRemoved: { addListener: function (h) { onEvent('tabs.onRemoved', h); } },
        onActivated: { addListener: function (h) { onEvent('tabs.onActivated', h); } },
        onReplaced: { addListener: function () { } }
    };

    // -------------------------------------------------------------- scripting

    var scripting = {
        executeScript: function (details, cb) {
            if (cb) { call('scripting', 'executeScript', [details], cb); return; }
            return callPromise('scripting', 'executeScript', [details]);
        },
        insertCSS: function (details, cb) {
            var code = details && details.css ? details.css : '';
            if (details && details.files) {
                code = String(details.files).split(',').join('\n');
            }
            if (code) {
                var target = details.target || {};
                var tabId = target.tabId || null;
                var js = "(function(){var s=document.createElement('style');s.textContent=" +
                    JSON.stringify(code) + ";(document.head||document.documentElement).appendChild(s);})();";
                call('scripting', 'executeScript', [{ target: { tabId: tabId }, code: js }], cb);
                return;
            }
            if (cb) cb();
        }
    };

    // ---------------------------------------------------------------- action

    function makeAction(namespace) {
        return {
            setBadgeText: function (details, cb) { return call('action', 'setBadgeText', [details], cb); },
            setBadgeBackgroundColor: function (details, cb) {
                return call('action', 'setBadgeBackgroundColor', [details], cb);
            },
            setTitle: function (details, cb) { return call('action', 'setTitle', [details], cb); },
            setIcon: function (details, cb) { return call('action', 'setIcon', [details], cb); },
            enable: function (tabId) { return call('action', 'enable', [tabId]); },
            disable: function (tabId) { return call('action', 'disable', [tabId]); },
            openPopup: function (cb) { return call('action', 'openPopup', [], cb); },
            onClicked: { addListener: function (h) { onEvent(namespace + '.onClicked', h); } },
            onUpdated: { addListener: function (h) { onEvent(namespace + '.onUpdated', h); } }
        };
    }

    // --------------------------------------------------------------- cookies

    var cookies = {
        get: function (details, cb) {
            var list = null;
            call('cookies', 'get', [details], function (value) {
                list = value || [];
                if (cb) cb(list.length ? list[0] : null);
            });
            return list && list.length ? list[0] : null;
        },
        getAll: function (details, cb) {
            var list = null;
            call('cookies', 'getAll', [details], function (value) {
                list = value || [];
                if (cb) cb(list);
            });
            return list || [];
        },
        set: function (details, cb) { if (cb) cb(null); },
        remove: function (details, cb) { if (cb) cb(null); },
        onChanged: { addListener: function () { } }
    };

    // ------------------------------------------------------------ webRequest

    function makeWebRequestEvent(name) {
        return {
            addListener: function (handler, filter, extra) {
                call('webRequest', 'addListener', [{
                    event: name, filter: filter || {}, extra: extra || {}
                }]);
            },
            removeListener: function () { },
            hasListener: function () { return false; }
        };
    }

    // ------------------------------------------------------- destek sırası

    var chrome = {
        runtime: runtime,
        storage: {
            local: makeStorageArea('local'),
            sync: makeStorageArea('sync'),
            session: makeStorageArea('session'),
            managed: makeStorageArea('managed'),
            onChanged: { addListener: function (h) { onEvent('storage.onChanged', h); } }
        },
        tabs: tabs,
        scripting: scripting,
        extension: {
            getURL: runtime.getURL,
            getBackgroundPage: runtime.getBackgroundPage,
            isAllowedIncognitoAccess: function (cb) { if (cb) cb(false); },
            inIncognitoContext: false
        },
        i18n: {
            getMessage: function (key, substitutions) {
                var value = key;
                call('i18n', 'getMessage', [key], function (result) { value = result || key; });
                if (substitutions) {
                    var list = Array.isArray(substitutions) ? substitutions : [substitutions];
                    list.forEach(function (item, index) {
                        value = String(value).replace('$' + (index + 1), item);
                    });
                }
                return value;
            },
            getUILanguage: function () { return 'tr'; },
            getAcceptLanguages: function (cb) { if (cb) cb(['tr', 'en']); }
        },
        notifications: {
            create: function (id, options, cb) {
                var text = typeof options === 'string' ? options : (options && options.message) || '';
                call('notifications', 'create', [text], function () { if (cb) cb(id); });
            },
            clear: function (id, cb) { if (cb) cb(true); },
            onClicked: { addListener: function () { } }
        },
        alarms: {
            create: function () { },
            clear: function (name, cb) { if (cb) cb(true); },
            getAll: function (cb) { if (cb) cb([]); },
            onAlarm: { addListener: function () { } }
        },
        contextMenus: {
            create: function () { return 'anka-menu-' + Date.now(); },
            remove: function (id, cb) { if (cb) cb(); },
            removeAll: function (cb) { if (cb) cb(); },
            update: function () { },
            onClicked: { addListener: function (h) { onEvent('contextMenus.onClicked', h); } }
        },
        management: {
            getAll: function (cb) {
                if (cb) cb([{ id: EXT_ID, name: runtime.getManifest().name,
                    version: runtime.getManifest().version, enabled: true }]);
            },
            getSelf: function (cb) {
                if (cb) cb({ id: EXT_ID, name: runtime.getManifest().name,
                    version: runtime.getManifest().version, enabled: true });
            }
        },
        idle: {
            queryState: function (seconds, cb) { if (cb) cb('active'); },
            setDetectionInterval: function () { },
            onStateChanged: { addListener: function () { } }
        },
        permissions: {
            contains: function (permissions, cb) { if (cb) cb(true); return Promise.resolve(true); },
            request: function (permissions, cb) { if (cb) cb(true); return Promise.resolve(true); },
            remove: function (permissions, cb) { if (cb) cb(true); }
        },
        webRequest: {
            onBeforeRequest: makeWebRequestEvent('onBeforeRequest'),
            onBeforeSendHeaders: makeWebRequestEvent('onBeforeSendHeaders'),
            onSendHeaders: makeWebRequestEvent('onSendHeaders'),
            onHeadersReceived: makeWebRequestEvent('onHeadersReceived'),
            onResponseStarted: makeWebRequestEvent('onResponseStarted'),
            onCompleted: makeWebRequestEvent('onCompleted'),
            onErrorOccurred: makeWebRequestEvent('onErrorOccurred')
        },
        action: makeAction('action'),
        browserAction: makeAction('browserAction'),
        pageAction: makeAction('pageAction'),
        declarativeNetRequest: {
            updateDynamicRules: function () { return Promise.resolve(); },
            getDynamicRules: function () { return Promise.resolve([]); },
            getEnabledRulesets: function () { return Promise.resolve([]); }
        }
    };

    chrome.browserAction.setIcon = chrome.action.setIcon;
    chrome.browserAction.setBadgeText = chrome.action.setBadgeText;
    chrome.browserAction.setTitle = chrome.action.setTitle;

    // var veya global.chrome zaten tanımlıysa üzerine yazma (güvenlik)
    if (!global.chrome) {
        try { global.chrome = chrome; } catch (e) { /* yok say */ }
    }
    if (!global.browser) {
        try { global.browser = chrome; } catch (e) { /* yok say */ }
    }
    if (BG && typeof BG.log === 'function') {
        BG.log('chrome.* shim yüklendi: ' + runtime.getManifest().name);
    }
})(window);
