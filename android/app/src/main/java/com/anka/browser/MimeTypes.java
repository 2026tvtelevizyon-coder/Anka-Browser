/*
 * ANKA Browser — MIME türleri (Java)
 *
 * İç sayfalar ve uzantı dosyaları WebView'e sunulurken doğru Content-Type
 * değerinin verilmesi gerekir; aksi halde tarayıcı betikleri çalıştırmaz.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser;

public final class MimeTypes {

    private MimeTypes() { }

    public static String forPath(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        String ext = lower.substring(dot + 1);
        switch (ext) {
            case "html": case "htm": return "text/html";
            case "js": case "mjs": return "application/javascript";
            case "css": return "text/css";
            case "json": case "webmanifest": return "application/json";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "ico": return "image/x-icon";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            case "txt": return "text/plain";
            case "xml": return "text/xml";
            case "glsl": case "vert": case "frag": return "text/plain";
            case "wgsl": return "text/plain";
            case "wasm": return "application/wasm";
            case "mp3": return "audio/mpeg";
            case "mp4": return "video/mp4";
            default: return "application/octet-stream";
        }
    }

    /** Metin tabanlı mı? (HTML enjeksiyonu için gerekli) */
    public static boolean isTextual(String mime) {
        return mime.startsWith("text/") || mime.equals("application/javascript")
                || mime.equals("application/json") || mime.equals("image/svg+xml");
    }

    public static boolean isHtml(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(".html") || lower.endsWith(".htm");
    }
}
