/*
 * ANKA Browser — içerik betiği chrome.* shim
 *
 * Bu dosya, uzantının eşleşen sayfalara enjekte ettiği içerik betiklerinden
 * ÖNCE çalıştırılır (ExtensionRuntime.buildContentScript). İçerik betiklerine
 * chrome.* API'lerinin sayfalarda kullanılabilecek alt kümesini sağlar ve
 * arka plan sayfasıyla mesajlaşmayı kurar.
 *
 * Bilinen sınırlama: Android WebView'de içerik betikleri yalıtılmış dünyada
 * (isolated world) çalıştırılamadığı için sayfa bağlamında çalışır. Bu nedenle
 * yalnızca açıkça izin verilen uzantı kimlikleri için köprü kurulur.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function (global) {
    'use strict';

    var EXT_ID = global.__ANKA_EXT_ID__ || '';
    var INFO = global.__ANKA_EXT_INFO__ || { name: 'ANKA uzantısı', version: '0', manifest: {} };
    var BRIDGE = global.AnkaExtPage || null;
    var nextId = 1;
    var waiting = {};
    var onMessageListeners = [];
    var eventListeners = {};
    var lastError = null;

    function parse(raw) {
        if (raw === null || raw === undefined) return null;
        if (typeof raw === 'object') return raw;
        if (raw === '') return null;
        try { return JSON.parse(raw); } catch (e) { return { error: 'geçersiz yanıt' }; }
    }

    /** chrome.* çağrısı → köprü (senkron yanıt veya asenkron geri çağrı). */
    function call(apiName, method, args, cb) {
        if (!BRIDGE || typeof BRIDGE.pageCall !== 'function') {
            lastError = { message: 'ANKA köprüsü yok' };
            if (cb) cb(undefined);
            return { error: lastError.message };
        }
        var id = nextId++;
        var response = parse(BRIDGE.pageCall(EXT_ID, JSON.stringify({
            id: id, api: apiName, method: method, args: args || [], extId: EXT_ID
        })));
        if (response && response.pending) {
            waiting[id] = cb;
            return { pending: true };
        }
        if (response && response.ok) {
            lastError = null;
            if (cb) cb(response.value);
            return { value: response.value, ok: true };
        }
        var message = response && response.error ? response.error : 'bilinmeyen hata';
        lastError = { message: message };
        if (cb) cb(undefined);
        return { error: message };
    }

    function callPromise(apiName, method, args) {
        return new Promise(function (resolve, reject) {
            var result = call(apiName, method, args, function (value) { resolve(value); });
            if (result && result.error) reject(new Error(result.error));
        });
    }

    // ------------------------------------------------------------- mesaj kanalı

    /** Arka plandan bu sayfaya gelen mesaj (ExtensionRuntime.messageToTab). */
    global.__ankaExtMessage = function (messageJson, senderJson, callbackId, kind) {
        var message = messageJson;
        try { message = JSON.parse(messageJson); } catch (e) { /* dize */ }
        var sender = {};
        try { sender = typeof senderJson === 'string' ? JSON.parse(senderJson) : senderJson; }
        catch (e) { sender = {}; }
        sender.id = sender.id || EXT_ID;
        var responded = false;
        function sendResponse(response) {
            if (responded) return;
            responded = true;
            try {
                if (BRIDGE && typeof BRIDGE.respond === 'function') {
                    BRIDGE.respond(JSON.stringify(response === undefined ? null : response), callbackId);
                }
            } catch (e) {
                console.error('[ANKA içerik shim] sendResponse: ' + e);
            }
        }
        for (var i = 0; i < onMessageListeners.length; i++) {
            try {
                if (onMessageListeners[i](message, sender, sendResponse) === true) return;
            } catch (e) {
                console.error('[ANKA içerik shim] onMessage: ' + e);
            }
        }
    };

    /** Köprüden gelen asenkron yanıt. */
    global.__ankaExtCallback = function (callbackId, error, result, isLast) {
        var cb = waiting[callbackId];
        if (error) {
            lastError = { message: String(error) };
            if (cb) cb(undefined);
        } else if (cb) {
            lastError = null;
            cb(result);
        }
        if (isLast !== false) delete waiting[callbackId];
    };

    /** Uzantı olayları (chrome.tabs.onUpdated vb.). */
    global.__ankaExtEvent = function (event, payload) {
        (eventListeners[event] || []).forEach(function (handler) {
            try { handler(payload); } catch (e) { console.error(e); }
        });
    };

    function onEvent(name, handler) {
        (eventListeners[name] = eventListeners[name] || []).push(handler);
    }

    // ------------------------------------------------------------------ storage

    function storageArea(area) {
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
            onChanged: { addListener: function (h) { onEvent('storage.onChanged.' + area, h); } }
        };
    }

    // ------------------------------------------------------------------ chrome

    var runtime = {
        id: EXT_ID,
        get lastError() { return lastError; },
        getManifest: function () { return INFO.manifest || {}; },
        getURL: function (path) {
            var result = call('runtime', 'getURL', [String(path === undefined ? '' : path)]);
            return result && result.value ? result.value : String(path || '');
        },
        getPlatformInfo: function (cb) { return call('runtime', 'getPlatformInfo', [], cb); },
        sendMessage: function () {
            var args = Array.prototype.slice.call(arguments);
            var cb = typeof args[args.length - 1] === 'function' ? args.pop() : null;
            var message = args.length > 1 ? args : args[0];
            if (cb) {
                var id = nextId++;
                waiting[id] = cb;
                try {
                    BRIDGE.pageSendMessage(EXT_ID, JSON.stringify(message === undefined ? null : message), id);
                } catch (e) {
                    delete waiting[id];
                    lastError = { message: String(e) };
                    cb(undefined);
                }
                return;
            }
            return callPromise('runtime', 'sendMessage', [message]);
        },
        connect: function () {
            return {
                postMessage: function () { }, disconnect: function () { },
                onMessage: { addListener: function () { } },
                onDisconnect: { addListener: function () { } }
            };
        },
        openOptionsPage: function (cb) { return call('runtime', 'openOptionsPage', [], cb); },
        onMessage: {
            addListener: function (handler) { onMessageListeners.push(handler); },
            removeListener: function (handler) {
                var index = onMessageListeners.indexOf(handler);
                if (index >= 0) onMessageListeners.splice(index, 1);
            },
            hasListener: function (handler) { return onMessageListeners.indexOf(handler) >= 0; }
        },
        onInstalled: { addListener: function (h) { onEvent('runtime.onInstalled', h); } },
        onStartup: { addListener: function (h) { onEvent('runtime.onStartup', h); } }
    };

    var chrome = {
        runtime: runtime,
        storage: {
            local: storageArea('local'),
            sync: storageArea('sync'),
            session: storageArea('session'),
            onChanged: { addListener: function (h) { onEvent('storage.onChanged', h); } }
        },
        tabs: {
            query: function (info, cb) {
                if (typeof info === 'function') { cb = info; info = {}; }
                var out = [];
                call('tabs', 'query', [info || {}], function (value) {
                    out = value || [];
                    if (cb) cb(out);
                });
                return out;
            },
            getCurrent: function (cb) {
                var value = null;
                call('tabs', 'getCurrent', [], function (tab) { value = tab; if (cb) cb(tab); });
                return value;
            },
            sendMessage: function (tabId, message, options, cb) {
                if (typeof options === 'function') cb = options;
                call('tabs', 'sendMessage', [tabId, message], cb);
            },
            onUpdated: { addListener: function (h) { onEvent('tabs.onUpdated', h); } },
            onActivated: { addListener: function (h) { onEvent('tabs.onActivated', h); } },
            onRemoved: { addListener: function (h) { onEvent('tabs.onRemoved', h); } }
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
            getUILanguage: function () { return 'tr'; }
        },
        extension: { getURL: runtime.getURL, inIncognitoContext: false, isAllowedIncognitoAccess: function (cb) { if (cb) cb(false); } }
    };

    if (!global.chrome) {
        try { global.chrome = chrome; } catch (e) { /* yok say */ }
    }
    if (!global.browser) {
        try { global.browser = chrome; } catch (e) { /* yok say */ }
    }

    if (BRIDGE && typeof BRIDGE.log === 'function') {
        BRIDGE.log('içerik shim hazır: ' + (INFO.name || EXT_ID));
    }
})(window);
