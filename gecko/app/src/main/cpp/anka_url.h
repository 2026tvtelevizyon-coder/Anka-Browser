/*
 * ANKA Browser (GeckoView) — native URL helpers
 */
#ifndef ANKA_GECKO_URL_H
#define ANKA_GECKO_URL_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

enum {
    ANKA_KIND_HOST = 0,
    ANKA_KIND_QUERY = 1,
    ANKA_KIND_SCHEME = 2,
};

int anka_classify(const char *input);
void anka_host(const char *url, char *out, size_t out_size);
const char *anka_version(void);

#ifdef __cplusplus
}
#endif

#endif /* ANKA_GECKO_URL_H */
