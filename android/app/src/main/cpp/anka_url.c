/*
 * ANKA Browser — anka_url.c
 * Basit, hızlı ve bağımsız URL ayrıştırıcı (C11).
 *
 * Hem derleme zamanı araçları (tools/native/urlgen) hem de Android JNI
 * kütüphanesi (libanka.so) tarafından aynı kaynak dosya kullanılır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include "anka_url.h"

#include <ctype.h>
#include <string.h>
#include <stdlib.h>

static int is_scheme_char(char c) {
    return isalnum((unsigned char)c) || c == '+' || c == '-' || c == '.';
}

void anka_url_init(anka_url *u) {
    memset(u, 0, sizeof(*u));
}

/* Küçük harfe çevirir (ASCII). */
static void lower_copy(char *dst, const char *src, size_t max) {
    size_t i = 0;
    for (; src[i] && i + 1 < max; i++) {
        dst[i] = (char)tolower((unsigned char)src[i]);
    }
    dst[i] = '\0';
}

/* IPv4 adresi mi? (tüm etiketler sayısal ve 4 etiket) */
static int looks_like_ipv4(const char *host) {
    int labels = 1;
    for (const char *p = host; *p; p++) {
        if (*p == '.') { labels++; continue; }
        if (!isdigit((unsigned char)*p)) return 0;
    }
    return labels == 4;
}

/* Yetki kısmını (host:port) ayrıştırıp alan adını ayıklar. */
static void parse_authority(const char *start, const char *end, anka_url *out) {
    const char *host_start = start;
    for (const char *q = start; q < end; q++) {
        if (*q == '@') host_start = q + 1;   /* user:pass@ kısmını at */
    }
    const char *host_end = end;
    if (*host_start != '[') {                /* IPv6 köşeli parantez içinde olabilir */
        for (const char *q = host_start; q < end; q++) {
            if (*q == ':') { host_end = q; break; }
        }
    } else {
        for (const char *q = host_start; q < end; q++) {
            if (*q == ']') { host_end = q + 1; break; }
        }
    }
    size_t hlen = (size_t)(host_end - host_start);
    if (hlen >= ANKA_URL_HOST_MAX) hlen = ANKA_URL_HOST_MAX - 1;
    lower_copy(out->host, host_start, hlen + 1);
    size_t hl = strlen(out->host);
    while (hl > 0 && out->host[hl - 1] == '.') out->host[--hl] = '\0';
}

int anka_url_parse(const char *input, anka_url *out) {
    if (input == NULL || out == NULL) return 0;
    anka_url_init(out);

    const char *p = input;
    while (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') p++;

    /* 1) şema */
    int had_scheme = 0;
    const char *colon = strchr(p, ':');
    if (colon != NULL && colon != p && (size_t)(colon - p) < ANKA_URL_SCHEME_MAX) {
        int valid = 1;
        for (const char *q = p; q < colon; q++) {
            if (!is_scheme_char(*q)) { valid = 0; break; }
        }
        /* "example.com:8080" gibi durumları şema sanmamak için ilk karakter harf olmalı
         * ve şemadan sonra iki eğik çizgi ya da tek eğik çizgi gelmeli. */
        if (valid && isalpha((unsigned char)*p) && (colon[1] == '/' || colon[1] == '\0')) {
            size_t n = (size_t)(colon - p);
            lower_copy(out->scheme, p, n + 1);
            p = colon + 1;
            had_scheme = 1;
        }
    }

    /* 2) yetki kısmı: //host  (şemasız girdilerde de baştaki host'u al) */
    if (p[0] == '/' && p[1] == '/') {
        p += 2;
        const char *authority_end = p;
        while (*authority_end && *authority_end != '/' && *authority_end != '?' &&
               *authority_end != '#') {
            authority_end++;
        }
        parse_authority(p, authority_end, out);
        p = authority_end;
    } else if (!had_scheme && *p != '/' && *p != '\0') {
        /* "ads.doubleclick.net/pagead/id" gibi şemasız adresler */
        const char *authority_end = p;
        while (*authority_end && *authority_end != '/' && *authority_end != '?' &&
               *authority_end != '#') {
            authority_end++;
        }
        if (memchr(p, ' ', (size_t)(authority_end - p)) == NULL) {
            parse_authority(p, authority_end, out);
        }
        if (out->host[0] != '\0') p = authority_end;
    }

    /* 3) yol / sorgu / parça */
    const char *path_start = p;
    const char *frag = strchr(p, '#');
    const char *query = strchr(p, '?');
    size_t path_len;
    if (query != NULL && (frag == NULL || query < frag)) {
        path_len = (size_t)(query - path_start);
        size_t qlen = frag ? (size_t)(frag - query) : strlen(query);
        if (qlen >= ANKA_URL_QUERY_MAX) qlen = ANKA_URL_QUERY_MAX - 1;
        memcpy(out->query, query, qlen);
        out->query[qlen] = '\0';
    } else if (frag != NULL) {
        path_len = (size_t)(frag - path_start);
    } else {
        path_len = strlen(path_start);
    }
    if (path_len >= ANKA_URL_PATH_MAX) path_len = ANKA_URL_PATH_MAX - 1;
    memcpy(out->path, path_start, path_len);
    out->path[path_len] = '\0';
    if (out->path[0] == '\0') {
        out->path[0] = '/';
        out->path[1] = '\0';
    }
    out->is_https = (strcmp(out->scheme, "https") == 0);
    out->is_special = (strcmp(out->scheme, "http") == 0) || out->is_https ||
                      (strcmp(out->scheme, "ws") == 0) || (strcmp(out->scheme, "wss") == 0) ||
                      (strcmp(out->scheme, "ftp") == 0) || (strcmp(out->scheme, "file") == 0);
    return out->host[0] != '\0' ? 1 : (out->scheme[0] != '\0' ? 1 : 0);
}

/*
 * Kabaca eTLD+1 (site alanı) çıkarımı. Genel ikinci seviye alanlar için
 * yaygın bir liste kullanır; tam PSL uygulaması Kotlin tarafında yapılır ve
 * bu fonksiyon hızlı yol (fast path) içindir.
 */
static const char *const common_second_level[] = {
    "co.uk", "org.uk", "ac.uk", "gov.uk", "com.tr", "org.tr", "net.tr", "gov.tr",
    "edu.tr", "gen.tr", "web.tr", "com.br", "com.au", "co.jp", "co.kr", "com.cn",
    "co.in", "com.mx", "com.ar", "co.za", "com.ru", "co.nz", "com.sg", "com.hk",
    "co.il", "com.ua", "com.pl", "com.tw", "or.jp", "ne.jp", "com.my", "com.ph",
    NULL
};

void anka_url_site_domain(const char *host, char *out, size_t out_size) {
    if (host == NULL || out == NULL || out_size == 0) return;
    size_t len = strlen(host);
    /* IP adresleri ve köşeli parantezli IPv6 olduğu gibi kalır */
    if (looks_like_ipv4(host) || host[0] == '[') {
        lower_copy(out, host, out_size);
        return;
    }
    /* IPv4 / IPv6 / tek etiket */
    size_t dots = 0;
    for (size_t i = 0; i < len; i++) if (host[i] == '.') dots++;
    if (dots < 2) {
        lower_copy(out, host, out_size);
        return;
    }
    /* iki seviyeli ülke alanları */
    for (int i = 0; common_second_level[i] != NULL; i++) {
        size_t sl = strlen(common_second_level[i]);
        if (len > sl + 1 && strcmp(host + len - sl, common_second_level[i]) == 0 &&
            host[len - sl - 1] == '.') {
            /* bir etiket daha al */
            size_t cut = len - sl - 1;
            while (cut > 0 && host[cut - 1] != '.') cut--;
            lower_copy(out, host + cut, len - cut + 1 < out_size ? len - cut + 1 : out_size);
            return;
        }
    }
    /* son iki etiket */
    size_t cut = len;
    int seen = 0;
    for (size_t i = len; i > 0; i--) {
        if (host[i - 1] == '.') {
            if (++seen == 2) { cut = i; break; }
        }
    }
    lower_copy(out, host + cut, len - cut + 1 < out_size ? len - cut + 1 : out_size);
}

int anka_url_is_third_party(const char *request_host, const char *page_host) {
    if (request_host == NULL || page_host == NULL) return 0;
    if (page_host[0] == '\0') return 0;
    char a[ANKA_URL_HOST_MAX], b[ANKA_URL_HOST_MAX];
    anka_url_site_domain(request_host, a, sizeof(a));
    anka_url_site_domain(page_host, b, sizeof(b));
    return strcmp(a, b) != 0;
}
