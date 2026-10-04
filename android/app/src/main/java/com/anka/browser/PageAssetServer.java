/*
 * ANKA Browser — iç sayfa ve uzantı kaynak sunucusu (Java)
 *
 * ANKA'nın iç sayfaları (anka://newtab, anka://settings …) ile uzantı
 * kaynakları `http://127.0.0.1:47821/...` adresleri altında sunulur. Bu
 * adresler WebView'de shouldInterceptRequest tarafından yakalanır ve diskten
 * (varlıklar / uzantı klasörü) okunur; gerçek bir ağ bağlantısı kurulmaz.
 *
 * Gerçek bir HTTP kaynağı kullanmanın nedeni: göreli yolların, fetch()/WebGL
 * gölgelendirici yüklemelerinin ve localStorage gibi depolama API'lerinin
 * düzgün çalışması için geçerli bir kaynak (origin) gerekir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.webkit.WebResourceResponse;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class PageAssetServer {

    private static final String TAG = "AnkaPages";

    public static final String HOST = "127.0.0.1";
    public static final int PORT = 47821;
    public static final String ORIGIN = "http://" + HOST + ":" + PORT;

    private final Context context;
    private final ExtensionManager extensions;

    public PageAssetServer(Context context, ExtensionManager extensions) {
        this.context = context;
        this.extensions = extensions;
    }

    /** Bu adres ANKA tarafından mı sunuluyor? */
    public static boolean handles(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost();
        return HOST.equals(host) && uri.getPort() == PORT;
    }

    /** İsteği karşılar; bu sunucuya ait değilse null döner. */
    public WebResourceResponse handle(Uri uri) {
        String path = uri.getPath() == null ? "/" : uri.getPath();
        try {
            if (path.startsWith("/anka/")) {
                return assetResponse("anka/" + path.substring("/anka/".length()));
            }
            if (path.startsWith("/shaders/")) {
                return assetResponse("anka/shaders/" + path.substring("/shaders/".length()));
            }
            if (path.startsWith("/ext-shim/")) {
                return shimResponse(path);
            }
            if (path.startsWith("/ext/")) {
                return extensionResponse(path);
            }
            if (path.startsWith("/ext-icon/")) {
                return extensionIconResponse(path);
            }
            if (path.startsWith("/favicon/")) {
                return faviconResponse(path.substring("/favicon/".length()));
            }
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                    noCache(), new ByteArrayInputStream("bulunamadı".getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            Log.w(TAG, "iç sayfa hatası (" + path + "): " + e.getMessage());
            return new WebResourceResponse("text/plain", "utf-8", 500, "Error",
                    noCache(), new ByteArrayInputStream(
                            String.valueOf(e.getMessage()).getBytes(StandardCharsets.UTF_8)));
        }
    }

    // ------------------------------------------------------------------ varlıklar

    private WebResourceResponse assetResponse(String assetPath) throws IOException {
        InputStream in;
        try {
            in = context.getAssets().open(assetPath);
        } catch (IOException e) {
            Log.w(TAG, "varlık bulunamadı: " + assetPath);
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                    noCache(), new ByteArrayInputStream(
                            ("varlık yok: " + assetPath).getBytes(StandardCharsets.UTF_8)));
        }
        String mime = MimeTypes.forPath(assetPath);
        Map<String, String> headers = noCache();
        headers.put("Access-Control-Allow-Origin", "*");
        // Yerel geliştirmede önbellek sorun çıkarmasın diye HTML/JS/CSS önbelleklenmez.
        return new WebResourceResponse(mime, "utf-8", 200, "OK", headers, in);
    }

    private WebResourceResponse shimResponse(String path) throws IOException {
        // /ext-shim/<extId>/<token>/<dosya>
        String[] parts = path.split("/");
        if (parts.length < 5) {
            return notFound("geçersiz shim yolu");
        }
        String extId = parts[2];
        String token = parts[3];
        String file = parts[4];
        if (!token.equals(extensions.tokenFor(extId))) {
            return notFound("jeton geçersiz");
        }
        String asset = "anka/ext/" + file;
        InputStream in;
        try {
            in = context.getAssets().open(asset);
        } catch (IOException e) {
            return notFound("shim bulunamadı: " + file);
        }
        byte[] data = CrxReader.readAll(in);
        String code = new String(data, StandardCharsets.UTF_8);
        // Shim, kendi uzantı kimliğini ve API köprüsünün adını bilir.
        String prefix = "window.__ANKA_EXT_ID__='" + extId + "';"
                + "window.__ANKA_SHIM_BASE__='" + ORIGIN + "/ext/" + extId + "/" + token + "/';"
                + "window.__ANKA_EXT_API__='AnkaExtBg';";
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/javascript; charset=utf-8");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("application/javascript", "utf-8", 200, "OK",
                headers, new ByteArrayInputStream((prefix + code).getBytes(StandardCharsets.UTF_8)));
    }

    // ------------------------------------------------------------------ uzantılar

    private WebResourceResponse extensionResponse(String path) throws IOException {
        // /ext/<extId>/<token>/<dosya yolu>
        String[] parts = path.split("/", 5);
        if (parts.length < 5) return notFound("geçersiz uzantı yolu");
        String extId = parts[1];
        String token = parts[2];
        String file = parts[4];
        if (!token.equals(extensions.tokenFor(extId))) {
            return notFound("jeton geçersiz");
        }
        Extension ext = extensions.byId(extId);
        if (ext == null) return notFound("uzantı kurulu değil");

        // Arka plan sayfası için sentetik HTML (MV2 background.scripts / MV3 service_worker)
        if (file.equals("__anka_background.html")) {
            String html = buildBackgroundHtml(ext, extId, token);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "text/html; charset=utf-8");
            headers.put("Cache-Control", "no-store");
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", headers,
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }

        File target = new File(ext.getDir(), file);
        if (!target.getCanonicalPath().startsWith(ext.getDir().getCanonicalPath())) {
            return notFound("dizin dışı erişim");
        }
        if (!target.exists() || target.isDirectory()) {
            return notFound("dosya yok: " + file);
        }
        String mime = MimeTypes.forPath(file);
        if (MimeTypes.isHtml(file)) {
            String html = new String(CrxReader.readAll(new FileInputStream(target)),
                    StandardCharsets.UTF_8);
            html = injectShim(html, extId, token);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "text/html; charset=utf-8");
            headers.put("Cache-Control", "no-store");
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", headers,
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("Access-Control-Allow-Origin", "*");
        return new WebResourceResponse(mime, null, 200, "OK", headers,
                new FileInputStream(target));
    }

    /** Uzantı HTML'lerine chrome.* köprüsünü en başta ekler. */
    private String injectShim(String html, String extId, String token) {
        String shimTag = "<script src=\"/ext-shim/" + extId + "/" + token
                + "/chrome-shim.js\"></script>\n"
                + "<script>window.__ANKA_EXT_ID__='" + extId + "';</script>\n";
        String lower = html.toLowerCase(java.util.Locale.ROOT);
        int headIndex = lower.indexOf("<head");
        if (headIndex >= 0) {
            int headEnd = html.indexOf('>', headIndex);
            if (headEnd > 0) {
                return html.substring(0, headEnd + 1) + "\n" + shimTag + html.substring(headEnd + 1);
            }
        }
        int htmlIndex = lower.indexOf("<html");
        if (htmlIndex >= 0) {
            int htmlEnd = html.indexOf('>', htmlIndex);
            if (htmlEnd > 0) {
                return html.substring(0, htmlEnd + 1) + "\n<head>" + shimTag + "</head>\n"
                        + html.substring(htmlEnd + 1);
            }
        }
        return shimTag + html;
    }

    /** Arka plan betiklerini yükleyen sentetik sayfa. */
    private String buildBackgroundHtml(Extension ext, String extId, String token) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html><html><head><meta charset=\"utf-8\">")
          .append("<script src=\"/ext-shim/").append(extId).append("/").append(token)
          .append("/chrome-shim.js\"></script>")
          .append("<script>window.__ANKA_EXT_ID__='").append(extId).append("';</script>")
          .append("</head><body>");
        if (ext.getManifest().getBackgroundScripts() != null) {
            for (String script : ext.getManifest().getBackgroundScripts()) {
                sb.append("<script src=\"").append(script).append("\"></script>");
            }
        }
        if (ext.getManifest().getBackgroundServiceWorker() != null) {
            // MV3: service worker yerine normal bir <script> olarak çalıştırılır
            sb.append("<script src=\"").append(ext.getManifest().getBackgroundServiceWorker())
              .append("\"></script>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private WebResourceResponse extensionIconResponse(String path) throws IOException {
        // /ext-icon/<extId>/<göreli yol>
        String[] parts = path.split("/", 4);
        if (parts.length < 4) return notFound("geçersiz simge yolu");
        String extId = parts[1 + 0];
        String rel = parts[3];
        Extension ext = extensions.byId(extId);
        if (ext == null) return notFound("uzantı yok");
        File file = new File(ext.getDir(), rel);
        if (!file.exists()) return notFound("simge yok");
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "max-age=3600");
        return new WebResourceResponse(MimeTypes.forPath(rel), null, 200, "OK", headers,
                new FileInputStream(file));
    }

    private WebResourceResponse faviconResponse(String name) throws IOException {
        File dir = new File(context.getCacheDir(), "favicons");
        File file = new File(dir, name);
        if (!file.exists()) return notFound("simge yok");
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "max-age=86400");
        return new WebResourceResponse("image/png", null, 200, "OK", headers,
                new FileInputStream(file));
    }

    // ---------------------------------------------------------------- yardımcılar

    private static Map<String, String> noCache() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store, no-cache, must-revalidate");
        headers.put("Pragma", "no-cache");
        return headers;
    }

    private static WebResourceResponse notFound(String message) {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", noCache(),
                new ByteArrayInputStream(message.getBytes(StandardCharsets.UTF_8)));
    }

    /** İç sayfaların JavaScript köprüsüne aktarılan yapılandırma. */
    public static String bootstrapScript(JSONObject config) {
        return "window.__ANKA_BOOTSTRAP__ = " + config.toString() + ";";
    }
}
