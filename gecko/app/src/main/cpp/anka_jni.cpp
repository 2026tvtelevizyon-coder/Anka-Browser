/*
 * ANKA Browser (GeckoView) — JNI köprüsü (Kotlin/Java ↔ C)
 */
#include <jni.h>
#include "anka_url.h"

extern "C" {

JNIEXPORT jint JNICALL
Java_com_anka_gecko_NativeAnka_classifyUrl(JNIEnv *env, jclass clazz, jstring input) {
    if (input == NULL) return ANKA_KIND_QUERY;
    const char *text = env->GetStringUTFChars(input, NULL);
    if (text == NULL) return ANKA_KIND_QUERY;
    int kind = anka_classify(text);
    env->ReleaseStringUTFChars(input, text);
    return kind;
}

JNIEXPORT jstring JNICALL
Java_com_anka_gecko_NativeAnka_extractHost(JNIEnv *env, jclass clazz, jstring url) {
    if (url == NULL) return env->NewStringUTF("");
    const char *text = env->GetStringUTFChars(url, NULL);
    if (text == NULL) return env->NewStringUTF("");
    char buffer[256];
    anka_host(text, buffer, sizeof(buffer));
    env->ReleaseStringUTFChars(url, text);
    return env->NewStringUTF(buffer);
}

JNIEXPORT jstring JNICALL
Java_com_anka_gecko_NativeAnka_nativeVersion(JNIEnv *env, jclass clazz) {
    return env->NewStringUTF(anka_version());
}

} /* extern "C" */
