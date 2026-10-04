/*
 * ANKA Browser — anka_url.h
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#ifndef ANKA_URL_H
#define ANKA_URL_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#define ANKA_URL_SCHEME_MAX 16
#define ANKA_URL_HOST_MAX   256
#define ANKA_URL_PATH_MAX   2048
#define ANKA_URL_QUERY_MAX  1024

typedef struct {
    char scheme[ANKA_URL_SCHEME_MAX];
    char host[ANKA_URL_HOST_MAX];
    char path[ANKA_URL_PATH_MAX];
    char query[ANKA_URL_QUERY_MAX];
    int  is_https;
    int  is_special;   /* http/https/ws/wss/ftp/file */
} anka_url;

void anka_url_init(anka_url *u);
int  anka_url_parse(const char *input, anka_url *out);
void anka_url_site_domain(const char *host, char *out, size_t out_size);
int  anka_url_is_third_party(const char *request_host, const char *page_host);

#ifdef __cplusplus
}
#endif

#endif /* ANKA_URL_H */
