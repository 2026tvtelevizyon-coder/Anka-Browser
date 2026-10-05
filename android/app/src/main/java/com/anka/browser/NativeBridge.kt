/*
 * ANKA Browser — yerel (C/C++) kütüphane köprüsü
 *
 * libanka.so, android/app/src/main/cpp altındaki C (anka_url.c) ve C++
 * (anka_filter_engine.cpp, anka_jni.cpp) kaynaklarından CMake ile derlenir
 * (bkz. cpp/CMakeLists.txt ve app/build.gradle.kts).
 *
 * Kütüphane yoksa (örneğin NDK'sız inşa edilmiş paketlerde) aynı mantığın
 * saf Kotlin karşılıkları kullanılır — uygulama her koşulda çalışır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import java.util.Locale

object NativeBridge {

    private var loaded = false
    private var engineHandle = 0L

    init {
        loaded = try {
            System.loadLibrary("anka")
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Yerel kütüphane kullanılabilir mi? */
    val isNativeAvailable: Boolean get() = loaded

    val backendName: String get() = if (loaded) "C/C++ (libanka.so)" else "Kotlin"

    // ---------------------------------------------------------- JNI bildirimleri
    private external fun nativeUrlParse(url: String): String?
    private external fun nativeSiteDomain(host: String): String
    private external fun nativeCreateEngine(): Long
    private external fun nativeLoadFilters(handle: Long, data: ByteArray): Boolean
    private external fun nativeShouldBlock(handle: Long, url: String, pageUrl: String,
                                           resourceType: Int): Int
    private external fun nativeCosmeticCss(handle: Long, host: String): String
    private external fun nativeEngineStats(handle: Long): String
    private external fun nativeReleaseEngine(handle: Long)

    // ------------------------------------------------------------- genel API

    /** "şema|alan|yol" biçiminde ayrıştırma (yerel C ayrıştırıcısı). */
    fun parseUrl(url: String): Triple<String, String, String> {
        if (loaded) {
            nativeUrlParse(url)?.let { parsed ->
                val parts = parsed.split('|')
                if (parts.size >= 3) return Triple(parts[0], parts[1], parts[2])
            }
        }
        return Triple("", "", "")
    }

    /** eTLD+1 çıkarımı — önce C, yoksa Kotlin yedeği. */
    fun siteDomain(host: String): String {
        if (host.isEmpty()) return ""
        if (loaded) {
            return try {
                nativeSiteDomain(host).ifEmpty { kotlinSiteDomain(host) }
            } catch (t: Throwable) {
                kotlinSiteDomain(host)
            }
        }
        return kotlinSiteDomain(host)
    }

    // ------------------------------------------------- ANKA Shield (çalışma zamanı)

    /** Filtre ikili dosyasını yerel motora yükler. Başarılıysa true. */
    fun loadFilterData(data: ByteArray): Boolean {
        if (!loaded) return false
        return try {
            if (engineHandle == 0L) engineHandle = nativeCreateEngine()
            if (engineHandle == 0L) false else nativeLoadFilters(engineHandle, data)
        } catch (t: Throwable) {
            false
        }
    }

    /** Yerel motor karar verir: 1 engelle, 0 izin ver, -1 karar yok. */
    fun nativeBlockDecision(url: String, pageUrl: String, resourceType: Int): Int {
        if (!loaded || engineHandle == 0L) return -1
        return try {
            nativeShouldBlock(engineHandle, url, pageUrl, resourceType)
        } catch (t: Throwable) {
            -1
        }
    }

    fun nativeCosmeticCss(host: String): String {
        if (!loaded || engineHandle == 0L) return ""
        return try {
            nativeCosmeticCss(engineHandle, host)
        } catch (t: Throwable) {
            ""
        }
    }

    fun nativeStats(): String {
        if (!loaded || engineHandle == 0L) return ""
        return try {
            nativeEngineStats(engineHandle)
        } catch (t: Throwable) {
            ""
        }
    }

    fun releaseEngine() {
        if (loaded && engineHandle != 0L) {
            try { nativeReleaseEngine(engineHandle) } catch (t: Throwable) { /* yok say */ }
            engineHandle = 0L
        }
    }

    // ------------------------------------------------------------- Kotlin yedeği

    private val SECOND_LEVEL = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "com.tr", "org.tr", "net.tr", "gov.tr",
        "edu.tr", "gen.tr", "web.tr", "com.br", "com.au", "co.jp", "co.kr", "com.cn",
        "co.in", "com.mx", "com.ar", "co.za", "com.ru", "co.nz", "com.sg", "com.hk",
        "co.il", "com.ua", "com.pl", "com.tw", "or.jp", "ne.jp", "com.my", "com.ph"
    )

    fun kotlinSiteDomain(host: String): String {
        val h = host.lowercase(Locale.ROOT).trimEnd('.')
        if (h.isEmpty()) return ""
        if (h.startsWith("[")) return h                       // IPv6
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(h)) return h
        val labels = h.split('.')
        if (labels.size <= 2) return h
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (SECOND_LEVEL.contains(lastTwo)) labels.takeLast(3).joinToString(".")
        else lastTwo
    }
}
