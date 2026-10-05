/*
 * ANKA Browser (GeckoView) — C/C++ yerel katman köprüsü (JNI)
 *
 * Adres sınıflandırma ve alan adı çözümleme C dilinde yapılır; ayrıca yerel
 * katmanın sürümü Hakkında ekranında gösterilir.
 */
package com.anka.gecko;

public final class NativeAnka {

    private static boolean loaded;

    static {
        try {
            System.loadLibrary("ankanative");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    private NativeAnka() { }

    public static boolean available() { return loaded; }

    public static String backendName() {
        return loaded ? "C/C++ yerel katman (" + nativeVersion() + ")" : "saf Java";
    }

    /** 0 = alan adı, 1 = arama sorgusu, 2 = özel şema. */
    public static int classify(String input) {
        if (!loaded || input == null) return -1;
        try {
            return classifyUrl(input);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Alan adını ayıklar (yoksa boş dize). */
    public static String hostOf(String url) {
        if (!loaded || url == null) return "";
        try {
            String host = extractHost(url);
            return host == null ? "" : host;
        } catch (Throwable t) {
            return "";
        }
    }

    private static native int classifyUrl(String input);
    private static native String extractHost(String url);
    private static native String nativeVersion();
}
