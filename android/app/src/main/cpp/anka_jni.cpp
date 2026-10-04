/*
 * ANKA Browser — JNI köprüsü
 *
 * Kotlin tarafındaki NativeBridge.kt ile birebir eşleşen yerel metotlar.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include <jni.h>

#include <android/log.h>
#include <cstring>
#include <string>
#include <vector>

#include "anka_filter_engine.h"
#include "anka_url.h"

#define LOG_TAG "AnkaNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::string jstring_to_string(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *chars = env->GetStringUTFChars(s, nullptr);
    if (chars == nullptr) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

jstring string_to_jstring(JNIEnv *env, const std::string &s) {
    return env->NewStringUTF(s.c_str());
}

anka::FilterSet *as_engine(jlong handle) {
    return reinterpret_cast<anka::FilterSet *>(static_cast<intptr_t>(handle));
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_anka_browser_NativeBridge_nativeUrlParse(JNIEnv *env, jobject /*thiz*/, jstring url) {
    std::string input = jstring_to_string(env, url);
    anka_url parsed;
    if (!anka_url_parse(input.c_str(), &parsed)) return nullptr;
    std::string out = std::string(parsed.scheme) + "|" + parsed.host + "|" + parsed.path;
    return string_to_jstring(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_anka_browser_NativeBridge_nativeSiteDomain(JNIEnv *env, jobject /*thiz*/, jstring host) {
    std::string input = jstring_to_string(env, host);
    char buf[ANKA_URL_HOST_MAX];
    buf[0] = '\0';
    anka_url_site_domain(input.c_str(), buf, sizeof(buf));
    return string_to_jstring(env, std::string(buf));
}

JNIEXPORT jlong JNICALL
Java_com_anka_browser_NativeBridge_nativeCreateEngine(JNIEnv * /*env*/, jobject /*thiz*/) {
    auto *engine = new anka::FilterSet();
    LOGI("ANKA Shield yerel motoru oluşturuldu: %p", static_cast<void *>(engine));
    return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

JNIEXPORT jboolean JNICALL
Java_com_anka_browser_NativeBridge_nativeLoadFilters(JNIEnv *env, jobject /*thiz*/, jlong handle,
                                                     jbyteArray data) {
    anka::FilterSet *engine = as_engine(handle);
    if (engine == nullptr || data == nullptr) return JNI_FALSE;
    const jsize size = env->GetArrayLength(data);
    std::vector<uint8_t> buffer(static_cast<size_t>(size));
    env->GetByteArrayRegion(data, 0, size, reinterpret_cast<jbyte *>(buffer.data()));

    anka::FilterSet loaded;
    if (!anka::FilterSet::deserialize(buffer.data(), buffer.size(), loaded)) {
        LOGE("filtre ikili dosyası okunamadı (%d bayt)", static_cast<int>(size));
        return JNI_FALSE;
    }
    // Mevcut motorun içeriğini yüklenen verilerle değiştir.
    *engine = std::move(loaded);
    const auto &st = engine->stats();
    LOGI("filtreler yüklendi: %llu ağ kuralı, %llu kozmetik kural",
         static_cast<unsigned long long>(st.net_rules),
         static_cast<unsigned long long>(st.cosmetic));
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_anka_browser_NativeBridge_nativeShouldBlock(JNIEnv *env, jobject /*thiz*/, jlong handle,
                                                     jstring url, jstring page_url,
                                                     jint resource_type) {
    anka::FilterSet *engine = as_engine(handle);
    if (engine == nullptr) return -1;
    std::string u = jstring_to_string(env, url);
    std::string p = jstring_to_string(env, page_url);
    return engine->should_block(u, p, static_cast<uint16_t>(resource_type)) ? 1 : 0;
}

JNIEXPORT jstring JNICALL
Java_com_anka_browser_NativeBridge_nativeCosmeticCss(JNIEnv *env, jobject /*thiz*/, jlong handle,
                                                     jstring host) {
    anka::FilterSet *engine = as_engine(handle);
    if (engine == nullptr) return nullptr;
    std::string h = jstring_to_string(env, host);
    return string_to_jstring(env, engine->cosmetic_css(h));
}

JNIEXPORT jstring JNICALL
Java_com_anka_browser_NativeBridge_nativeEngineStats(JNIEnv *env, jobject /*thiz*/, jlong handle) {
    anka::FilterSet *engine = as_engine(handle);
    if (engine == nullptr) return nullptr;
    const auto &st = engine->stats();
    char buf[256];
    snprintf(buf, sizeof(buf),
             "{\"backend\":\"C++\",\"netRules\":%llu,\"cosmeticRules\":%llu,\"lines\":%llu,"
             "\"skipped\":%llu}",
             static_cast<unsigned long long>(st.net_rules),
             static_cast<unsigned long long>(st.cosmetic),
             static_cast<unsigned long long>(st.lines),
             static_cast<unsigned long long>(st.skipped));
    return string_to_jstring(env, std::string(buf));
}

JNIEXPORT void JNICALL
Java_com_anka_browser_NativeBridge_nativeReleaseEngine(JNIEnv * /*env*/, jobject /*thiz*/,
                                                       jlong handle) {
    anka::FilterSet *engine = as_engine(handle);
    delete engine;
}

}  // extern "C"
