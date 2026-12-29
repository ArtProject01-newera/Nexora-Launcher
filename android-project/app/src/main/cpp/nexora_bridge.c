#include <jni.h>
#include <stdlib.h>
#include <android/log.h>

#define LOG_TAG "NEXORA_BRIDGE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

JNIEXPORT jstring JNICALL
Java_com_nexora_launcher_engine_NativeBridgeInfo_nativeDetectedArch(JNIEnv *env, jclass clazz) {
#if defined(__aarch64__)
    return (*env)->NewStringUTF(env, "arm64-v8a");
#elif defined(__arm__)
    return (*env)->NewStringUTF(env, "armeabi-v7a");
#elif defined(__x86_64__)
    return (*env)->NewStringUTF(env, "x86_64");
#else
    return (*env)->NewStringUTF(env, "unknown");
#endif
}

JNIEXPORT jint JNICALL
Java_com_nexora_launcher_engine_NativeBridgeInfo_nativeSetEnv(
        JNIEnv *env,
        jclass clazz,
        jstring key,
        jstring value
) {
    if (key == NULL || value == NULL) {
        return -1;
    }
    const char *c_key = (*env)->GetStringUTFChars(env, key, NULL);
    if (c_key == NULL) {
        return -1;
    }
    const char *c_val = (*env)->GetStringUTFChars(env, value, NULL);
    if (c_val == NULL) {
        (*env)->ReleaseStringUTFChars(env, key, c_key);
        return -1;
    }
    int result = -1;
    if (c_key[0] != '\0') {
        result = setenv(c_key, c_val, 1);
        LOGI("setenv %s (status=%d)", c_key, result);
    }
    (*env)->ReleaseStringUTFChars(env, key, c_key);
    (*env)->ReleaseStringUTFChars(env, value, c_val);
    return result;
}
