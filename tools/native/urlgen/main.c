/*
 * ANKA Browser — urlgen (C11, host aracı)
 *
 * Uygulamanın C URL ayrıştırıcısını (android/app/src/main/cpp/anka_url.c)
 * derleme sırasında test eder ve rapor üretir. Böylece APK'ya giren
 * ayrıştırma mantığı her derlemede doğrulanmış olur.
 *
 * Kullanım:
 *     urlgen --selftest          # gömülü testleri çalıştırır
 *     urlgen <url> [<url> ...]   # verilen adresleri ayrıştırıp yazdırır
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include "anka_url.h"

#include <stdio.h>
#include <string.h>

typedef struct {
    const char *url;
    const char *scheme;
    const char *host;
    const char *site;
    int is_https;
} test_case;

static const test_case tests[] = {
    {"https://www.example.com/path?q=1#frag", "https", "www.example.com", "example.com", 1},
    {"http://Ads.Example.COM.", "http", "ads.example.com", "example.com", 0},
    {"https://sub.haber.com.tr/son-dakika", "https", "sub.haber.com.tr", "haber.com.tr", 1},
    {"https://a.b.co.uk/x", "https", "a.b.co.uk", "b.co.uk", 1},
    {"https://tracker.net:8443/collect?v=1", "https", "tracker.net", "tracker.net", 1},
    {"https://user:pass@secure.site.io/login", "https", "secure.site.io", "site.io", 1},
    {"http://127.0.0.1:8080/local", "http", "127.0.0.1", "127.0.0.1", 0},
    {"ads.doubleclick.net/pagead/id", "", "ads.doubleclick.net", "doubleclick.net", 0},
};

static int run_selftest(void) {
    int failed = 0;
    printf("ANKA URL ayrıştırıcı öz-testi\n");
    printf("---------------------------------------------------------------\n");
    for (size_t i = 0; i < sizeof(tests) / sizeof(tests[0]); i++) {
        const test_case *t = &tests[i];
        anka_url u;
        anka_url_parse(t->url, &u);
        char site[ANKA_URL_HOST_MAX];
        anka_url_site_domain(u.host, site, sizeof(site));

        int ok = 1;
        if (strcmp(u.scheme, t->scheme) != 0) ok = 0;
        if (strcmp(u.host, t->host) != 0) ok = 0;
        if (strcmp(site, t->site) != 0) ok = 0;
        if (u.is_https != t->is_https) ok = 0;

        printf("%-46s %s\n", t->url, ok ? "OK" : "BAŞARISIZ");
        if (!ok) {
            printf("    beklenen : şema=%s alan=%s site=%s https=%d\n",
                   t->scheme, t->host, t->site, t->is_https);
            printf("    bulunan  : şema=%s alan=%s site=%s https=%d\n",
                   u.scheme, u.host, site, u.is_https);
            failed++;
        }
    }
    /* üçüncü taraf testi */
    int tp = anka_url_is_third_party("ads.example.net", "www.example.com");
    int fp = anka_url_is_third_party("cdn.example.com", "www.example.com");
    printf("%-46s %s\n", "third-party ayrımı (ads.example.net)",
           tp == 1 ? "OK" : "BAŞARISIZ");
    printf("%-46s %s\n", "first-party ayrımı (cdn.example.com)",
           fp == 0 ? "OK" : "BAŞARISIZ");
    if (tp != 1) failed++;
    if (fp != 0) failed++;
    printf("---------------------------------------------------------------\n");
    printf("%s (%d başarısız)\n", failed == 0 ? "TÜM TESTLER GEÇTİ" : "HATA VAR", failed);
    return failed == 0 ? 0 : 1;
}

int main(int argc, char **argv) {
    if (argc > 1 && strcmp(argv[1], "--selftest") == 0) {
        return run_selftest();
    }
    if (argc < 2) {
        fprintf(stderr, "kullanım: urlgen --selftest | urlgen <url> ...\n");
        return 2;
    }
    for (int i = 1; i < argc; i++) {
        anka_url u;
        anka_url_parse(argv[i], &u);
        char site[ANKA_URL_HOST_MAX];
        anka_url_site_domain(u.host, site, sizeof(site));
        printf("%s\n  şema=%s alan=%s yol=%s sorgu=%s site=%s https=%d\n",
               argv[i], u.scheme, u.host, u.path, u.query, site, u.is_https);
    }
    return 0;
}
