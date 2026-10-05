/*
 * ANKA Browser — Chrome eşleşme desenleri (match patterns)
 *
 * Örnek: "https : / / *.example.com" biçimindeki desenler (yıldız alt alan
 * adlarını kapsar). İçerik
 * betiklerinin ve host izinlerinin uygulanmasında kullanılır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import java.util.Locale

object MatchPatterns {

    /** Desenin geçerli olup olmadığını kontrol eder (`<all_urls>` dahil). */
    fun isValid(pattern: String): Boolean {
        if (pattern == "<all_urls>") return true
        val schemeEnd = pattern.indexOf("://")
        if (schemeEnd <= 0) return false
        val rest = pattern.substring(schemeEnd + 3)
        return rest.isNotEmpty()
    }

    fun matches(pattern: String, url: String): Boolean {
        if (pattern == "<all_urls>") {
            return url.startsWith("http://") || url.startsWith("https://") ||
                url.startsWith("file://") || url.startsWith("ftp://")
        }
        val schemeEnd = pattern.indexOf("://")
        if (schemeEnd <= 0) return false
        val scheme = pattern.substring(0, schemeEnd).lowercase(Locale.ROOT)
        val rest = pattern.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        val hostPattern = if (slash < 0) rest else rest.substring(0, slash)
        val pathPattern = if (slash < 0) "/*" else rest.substring(slash)

        val urlLower = url.lowercase(Locale.ROOT)
        val urlSchemeEnd = urlLower.indexOf("://")
        if (urlSchemeEnd <= 0) return false
        val urlScheme = urlLower.substring(0, urlSchemeEnd)
        if (scheme != "*" && scheme != urlScheme) return false

        val urlRest = urlLower.substring(urlSchemeEnd + 3)
        val urlSlash = urlRest.indexOf('/')
        val urlHost = if (urlSlash < 0) urlRest else urlRest.substring(0, urlSlash)
        val urlPath = if (urlSlash < 0) "/" else urlRest.substring(urlSlash)
        val hostOnly = urlHost.substringBefore(':')

        if (hostPattern != "*") {
            if (hostPattern.startsWith("*.")) {
                val suffix = hostPattern.substring(2)
                if (!hostOnly.endsWith(".$suffix") && hostOnly != suffix) return false
            } else if (hostPattern != hostOnly) {
                return false
            }
        }
        return globMatch(pathPattern, urlPath)
    }

    /** Chrome yol deseni: '*' her şeyle eşleşir. */
    fun globMatch(pattern: String, text: String): Boolean {
        if (pattern == "/*" || pattern == "*") return true
        var p = 0
        var t = 0
        var starP = -1
        var starT = 0
        while (t < text.length) {
            if (p < pattern.length && (pattern[p] == text[t] || pattern[p] == '*')) {
                if (pattern[p] == '*') {
                    starP = p++
                    starT = t
                } else {
                    p++
                    t++
                }
            } else if (starP >= 0) {
                p = starP + 1
                t = ++starT
            } else {
                return false
            }
        }
        while (p < pattern.length && pattern[p] == '*') p++
        return p == pattern.length
    }

    /** Uzantının içerik betiği bu URL'de çalışmalı mı? */
    fun anyMatches(patterns: List<String>, url: String): Boolean =
        patterns.any { matches(it, url) }
}
