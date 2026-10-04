/*
 * ANKA Browser (GeckoView) — yerel iç sayfa sunucusu
 *
 * İç sayfalar (anka://newtab, anka://settings …) 127.0.0.1 üzerinde çalışan
 * bu küçük HTTP sunucusundan sunulur. Sayfalar tarayıcı motoru içinde normal
 * bir web sayfası gibi çalışır; köprü çağrıları da aynı sunucunun /api
 * uçlarına gider (senkron XHR yerine fetch; sayfa başında bir kez önbelleğe
 * alınır). Böylece iç sayfalar WebView'e özgü hiçbir API kullanmaz.
 */
package com.anka.gecko;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class PageServer {

    private static final String TAG = "AnkaPages";
    private static final int DEFAULT_PORT = 47821;

    /** İç sayfaların köprüsü (MainActivity uygular). */
    public interface Api {
        String state();
        String op(String name, Map<String, String> args);
    }

    private static volatile String origin = "http://127.0.0.1:" + DEFAULT_PORT;

    private final Context context;
    private final Api api;
    private ServerSocket socket;
    private Thread thread;
    private int port = DEFAULT_PORT;

    public PageServer(Context context, Api api) {
        this.context = context.getApplicationContext();
        this.api = api;
    }

    public static String origin() { return origin; }

    public void start() {
        try {
            socket = new ServerSocket(DEFAULT_PORT, 32, InetAddress.getByName("127.0.0.1"));
            port = DEFAULT_PORT;
        } catch (IOException e) {
            try {
                socket = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
                port = socket.getLocalPort();
            } catch (IOException inner) {
                Log.e(TAG, "iç sayfa sunucusu başlatılamadı: " + inner);
                return;
            }
        }
        origin = "http://127.0.0.1:" + port;
        thread = new Thread(this::loop, "anka-pages");
        thread.setDaemon(true);
        thread.start();
        Log.i(TAG, "iç sayfa sunucusu hazır: " + origin);
    }

    public void stop() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) { }
    }

    private void loop() {
        while (true) {
            try (Socket client = socket.accept()) {
                handle(client);
            } catch (IOException e) {
                if (socket == null || socket.isClosed()) return;
            } catch (Throwable t) {
                Log.w(TAG, "istek işlenemedi: " + t);
            }
        }
    }

    private void handle(Socket client) throws IOException {
        InputStream in = client.getInputStream();
        OutputStream out = client.getOutputStream();

        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isEmpty()) return;
        String[] parts = requestLine.split(" ");
        String method = parts.length > 0 ? parts[0] : "GET";
        String path = parts.length > 1 ? parts[1] : "/";

        int contentLength = 0;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0 && "content-length".equals(
                    line.substring(0, colon).trim().toLowerCase(Locale.ROOT))) {
                try {
                    contentLength = Integer.parseInt(line.substring(colon + 1).trim());
                } catch (NumberFormatException ignored) { }
            }
        }
        String body = "";
        if (contentLength > 0) {
            byte[] buf = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                int n = in.read(buf, read, contentLength - read);
                if (n < 0) break;
                read += n;
            }
            body = new String(buf, 0, read, "UTF-8");
        }

        String query = "";
        if (path.contains("?")) {
            query = path.substring(path.indexOf('?') + 1);
            path = path.substring(0, path.indexOf('?'));
        }

        if (path.startsWith("/api/")) {
            respondJson(out, handleApi(path.substring(5), query, body));
            return;
        }
        if (path.startsWith("/anka/")) {
            byte[] data = readAsset("anka/" + path.substring("/anka/".length()));
            if (data == null) {
                respond(out, 404, "text/plain", "bulunamadı".getBytes("UTF-8"));
            } else {
                respond(out, 200, mime(path), data);
            }
            return;
        }
        respond(out, 404, "text/plain", "ANKA".getBytes("UTF-8"));
    }

    private String handleApi(String name, String query, String body) {
        try {
            if ("state".equals(name)) return api.state();
            if ("op".equals(name)) {
                Map<String, String> args = new HashMap<>();
                if (body != null && !body.isEmpty()) {
                    org.json.JSONObject json = new org.json.JSONObject(body);
                    java.util.Iterator<String> keys = json.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        Object value = json.opt(key);
                        args.put(key, value == null ? "" : String.valueOf(value));
                    }
                }
                for (String pair : query.split("&")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        args.put(URLDecoder.decode(pair.substring(0, eq), "UTF-8"),
                                URLDecoder.decode(pair.substring(eq + 1), "UTF-8"));
                    }
                }
                String op = args.remove("op");
                if (op == null || op.isEmpty()) {
                    return "{\"ok\":false,\"error\":\"işlem belirtilmedi\"}";
                }
                return api.op(op, args);
            }
        } catch (Throwable t) {
            Log.w(TAG, "api hatası (" + name + "): " + t);
            return "{\"ok\":false,\"error\":\"" + t.getClass().getSimpleName() + "\"}";
        }
        return "{\"ok\":false,\"error\":\"bilinmeyen uç\"}";
    }

    private void respondJson(OutputStream out, String json) throws IOException {
        respond(out, 200, "application/json; charset=utf-8", json.getBytes("UTF-8"));
    }

    private void respond(OutputStream out, int code, String mime, byte[] data) throws IOException {
        String header = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Not Found") + "\r\n"
                + "Content-Type: " + mime + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes("UTF-8"));
        out.write(data);
        out.flush();
    }

    private byte[] readAsset(String path) {
        try (InputStream in = context.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') out.write(c);
            if (out.size() > 8192) break;
        }
        if (c < 0 && out.size() == 0) return null;
        return out.toString("UTF-8");
    }

    private static String mime(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".html")) return "text/html; charset=utf-8";
        if (p.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (p.endsWith(".css")) return "text/css; charset=utf-8";
        if (p.endsWith(".json")) return "application/json; charset=utf-8";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".wgsl") || p.endsWith(".glsl")) return "text/plain; charset=utf-8";
        if (p.endsWith(".txt")) return "text/plain; charset=utf-8";
        return "application/octet-stream";
    }
}
