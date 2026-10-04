/*
 * ANKA Browser (GeckoView) — C adres çözümleyici
 *
 * Adres çubuğuna yazılan metnin adres mi arama sorgusu mu olduğuna karar verir
 * ve alan adını ayıklar. Aynı mantık Java tarafında da vardır (Urls.java); bu
 * yerel katman, motor ile arayüz arasında bağımsız bir doğrulama sağlar.
 */
#include "anka_url.h"

#include <ctype.h>
#include <string.h>

static int has_scheme(const char *text) {
    const char *colon = strchr(text, ':');
    if (colon == NULL || colon == text) return 0;
    for (const char *p = text; p < colon; p++) {
        if (!(isalnum((unsigned char) *p) || *p == '+' || *p == '-' || *p == '.')) return 0;
    }
    return 1;
}

static int looks_like_ip(const char *text) {
    int dots = 0, digits = 0;
    for (const char *p = text; *p; p++) {
        if (*p == '.') { dots++; digits = 0; }
        else if (isdigit((unsigned char) *p)) { digits++; if (digits > 3) return 0; }
        else if (*p == ':' || *p == '/') break;
        else return 0;
    }
    return dots == 3;
}

int anka_classify(const char *input) {
    if (input == NULL) return ANKA_KIND_QUERY;
    while (*input == ' ') input++;
    if (*input == '\0') return ANKA_KIND_QUERY;

    if (has_scheme(input)) return ANKA_KIND_SCHEME;

    int dot = 0, space = 0;
    for (const char *p = input; *p; p++) {
        if (*p == '.') dot = 1;
        if (*p == ' ') space = 1;
    }
    if (!space && dot) return ANKA_KIND_HOST;
    if (!space && looks_like_ip(input)) return ANKA_KIND_HOST;
    if (!space && strncmp(input, "localhost", 9) == 0) return ANKA_KIND_HOST;
    return ANKA_KIND_QUERY;
}

void anka_host(const char *url, char *out, size_t out_size) {
    if (out == NULL || out_size == 0) return;
    out[0] = '\0';
    if (url == NULL) return;

    const char *start = strstr(url, "://");
    start = (start != NULL) ? start + 3 : url;
    while (*start == '/') start++;

    const char *end = start;
    while (*end && *end != '/' && *end != '?' && *end != '#' && *end != ':') end++;

    size_t length = (size_t) (end - start);
    if (length >= out_size) length = out_size - 1;
    memcpy(out, start, length);
    out[length] = '\0';

    /* küçük harfe çevir */
    for (size_t i = 0; i < length; i++) {
        out[i] = (char) tolower((unsigned char) out[i]);
    }
    /* baştaki www. kırpılır (kalkan karşılaştırmaları için) */
    if (strncmp(out, "www.", 4) == 0) {
        memmove(out, out + 4, strlen(out + 4) + 1);
    }
}

const char *anka_version(void) {
    return "1.0.0-c";
}
