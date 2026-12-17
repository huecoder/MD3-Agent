#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

#define ERR_LEN 256

static void throw_io(JNIEnv *env, const char *message) {
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls != NULL) (*env)->ThrowNew(env, cls, message);
}

static uint8_t *read_file(JNIEnv *env, const char *path, size_t *len) {
    FILE *f = fopen(path, "rb");
    if (f == NULL) {
        throw_io(env, "model file is missing");
        return NULL;
    }
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t *data = size > 0 ? malloc((size_t) size) : NULL;
    if (data == NULL || fread(data, 1, (size_t) size, f) != (size_t) size) {
        free(data);
        fclose(f);
        throw_io(env, "model file could not be read");
        return NULL;
    }
    fclose(f);
    *len = (size_t) size;
    return data;
}

static jbyteArray to_bytes(JNIEnv *env, const char *text) {
    if (text == NULL) return NULL;
    jsize n = (jsize) strlen(text);
    jbyteArray out = (*env)->NewByteArray(env, n);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, n, (const jbyte *) text);
    return out;
}

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

JNIEXPORT jint JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeVersion(JNIEnv *env, jclass cls) {
    return (jint) tinyasr_version();
}

JNIEXPORT jlong JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeLoad(JNIEnv *env, jclass cls, jstring asrPath, jstring vadPath) {
    const char *asr_path = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad_path = (*env)->GetStringUTFChars(env, vadPath, NULL);
    size_t asr_len = 0, vad_len = 0;
    uint8_t *asr = read_file(env, asr_path, &asr_len);
    uint8_t *vad = asr != NULL ? read_file(env, vad_path, &vad_len) : NULL;
    (*env)->ReleaseStringUTFChars(env, asrPath, asr_path);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad_path);
    if (asr == NULL || vad == NULL) {
        free(asr);
        free(vad);
        return 0;
    }
    char err[ERR_LEN] = {0};
    tinyasr_models *models = tinyasr_load(asr, asr_len, vad, vad_len, err, ERR_LEN);
    free(asr);
    free(vad);
    if (models == NULL) {
        throw_io(env, err[0] != 0 ? err : "model could not be loaded");
        return 0;
    }
    return (jlong) (intptr_t) models;
}

JNIEXPORT void JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeFree(JNIEnv *env, jclass cls, jlong models) {
    tinyasr_free((tinyasr_models *) (intptr_t) models);
}

JNIEXPORT jint JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeUseBigCores(JNIEnv *env, jclass cls, jlong models) {
    int big = pin_to_big_cores();
    int threads = big > 4 ? 4 : big;
    tinyasr_set_threads((tinyasr_models *) (intptr_t) models, threads > 0 ? (uint32_t) threads : 1);
    return big;
}

JNIEXPORT jlong JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeSessionNew(JNIEnv *env, jclass cls, jlong models, jstring langs, jint beam) {
    const char *codes = langs != NULL ? (*env)->GetStringUTFChars(env, langs, NULL) : NULL;
    tinyasr_session *session = tinyasr_session_new((const tinyasr_models *) (intptr_t) models, codes, NULL, NULL, (uint32_t) beam, 0);
    if (codes != NULL) (*env)->ReleaseStringUTFChars(env, langs, codes);
    return (jlong) (intptr_t) session;
}

JNIEXPORT jbyteArray JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeSessionPush(JNIEnv *env, jclass cls, jlong session, jfloatArray pcm, jint length) {
    float *samples = malloc(sizeof(float) * (size_t) length);
    if (samples == NULL) return NULL;
    (*env)->GetFloatArrayRegion(env, pcm, 0, length, samples);
    const char *events = tinyasr_session_push((tinyasr_session *) (intptr_t) session, samples, (size_t) length);
    free(samples);
    return to_bytes(env, events);
}

JNIEXPORT jbyteArray JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeSessionFinish(JNIEnv *env, jclass cls, jlong session) {
    return to_bytes(env, tinyasr_session_finish((tinyasr_session *) (intptr_t) session));
}

JNIEXPORT void JNICALL Java_dev_huecoder_md3agent_voice_local_NativeAsr_nativeSessionFree(JNIEnv *env, jclass cls, jlong session) {
    tinyasr_session_free((tinyasr_session *) (intptr_t) session);
}
