#include <jni.h>
#include <android/log.h>
#include <stdlib.h>
#include <string.h>
#include "whisper.h"

#define TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_captioning_app_whisper_WhisperContext_nativeInitContext(
        JNIEnv *env, jobject thiz, jstring model_path) {

    const char *path = (*env)->GetStringUTFChars(env, model_path, NULL);
    LOGI("Loading whisper model from: %s", path);

    struct whisper_context_params cparams = whisper_context_default_params();
    struct whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);

    (*env)->ReleaseStringUTFChars(env, model_path, path);

    if (ctx == NULL) {
        LOGE("Failed to initialize whisper context");
        return 0;
    }

    LOGI("Whisper context initialized successfully");
    return (jlong)(intptr_t)ctx;
}

// Sanitize a string to be valid modified UTF-8 for JNI
static char *sanitize_utf8(const char *input) {
    if (input == NULL) return strdup("");

    size_t len = strlen(input);
    // Allocate extra space for potential replacements
    char *output = (char *)calloc(len + 1, sizeof(char));
    size_t out_idx = 0;

    for (size_t i = 0; i < len; i++) {
        unsigned char c = (unsigned char)input[i];
        if (c == 0) {
            break;
        } else if (c < 0x80) {
            // Valid ASCII
            output[out_idx++] = (char)c;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < len) {
            // 2-byte sequence
            output[out_idx++] = (char)c;
            output[out_idx++] = input[++i];
        } else if ((c & 0xF0) == 0xE0 && i + 2 < len) {
            // 3-byte sequence
            output[out_idx++] = (char)c;
            output[out_idx++] = input[++i];
            output[out_idx++] = input[++i];
        } else if ((c & 0xF8) == 0xF0 && i + 3 < len) {
            // 4-byte sequence
            output[out_idx++] = (char)c;
            output[out_idx++] = input[++i];
            output[out_idx++] = input[++i];
            output[out_idx++] = input[++i];
        } else {
            // Invalid byte, replace with space
            output[out_idx++] = ' ';
        }
    }
    output[out_idx] = '\0';
    return output;
}

JNIEXPORT jstring JNICALL
Java_com_captioning_app_whisper_WhisperContext_nativeTranscribe(
        JNIEnv *env, jobject thiz, jlong context_ptr, jfloatArray audio_data, jint num_threads) {

    struct whisper_context *ctx = (struct whisper_context *)(intptr_t)context_ptr;
    if (ctx == NULL) {
        return (*env)->NewStringUTF(env, "[Error: null context]");
    }

    jfloat *samples = (*env)->GetFloatArrayElements(env, audio_data, NULL);
    jsize n_samples = (*env)->GetArrayLength(env, audio_data);

    LOGI("Transcribing %d samples with %d threads", n_samples, num_threads);

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_progress   = 0;
    params.print_timestamps = 1;
    params.print_realtime   = 0;
    params.print_special    = 0;
    params.n_threads        = num_threads;
    params.language         = "en";
    params.translate        = 0;

    int ret = whisper_full(ctx, params, samples, n_samples);
    (*env)->ReleaseFloatArrayElements(env, audio_data, samples, 0);

    if (ret != 0) {
        LOGE("whisper_full failed with code %d", ret);
        return (*env)->NewStringUTF(env, "[Transcription failed]");
    }

    int n_segments = whisper_full_n_segments(ctx);
    LOGI("Transcription complete: %d segments", n_segments);

    // Calculate total size needed: each segment is "t0|t1|text\n"
    // 20 chars for t0, 20 for t1, 2 pipes, 1 newline = 43 overhead per segment
    size_t total_len = 0;
    for (int i = 0; i < n_segments; i++) {
        const char *text = whisper_full_get_segment_text(ctx, i);
        total_len += (text ? strlen(text) : 0) + 43;
    }

    if (total_len == 0) {
        return (*env)->NewStringUTF(env, "");
    }

    char *result = (char *)calloc(total_len + 1, sizeof(char));
    char line_prefix[64];
    for (int i = 0; i < n_segments; i++) {
        int64_t t0 = whisper_full_get_segment_t0(ctx, i);
        int64_t t1 = whisper_full_get_segment_t1(ctx, i);
        const char *text = whisper_full_get_segment_text(ctx, i);
        if (text) {
            snprintf(line_prefix, sizeof(line_prefix), "%lld|%lld|", (long long)t0, (long long)t1);
            strcat(result, line_prefix);
            strcat(result, text);
            if (i < n_segments - 1) strcat(result, "\n");
        }
    }

    // Sanitize for JNI safety
    char *safe_result = sanitize_utf8(result);
    free(result);

    jstring jresult = (*env)->NewStringUTF(env, safe_result);
    free(safe_result);
    return jresult;
}

JNIEXPORT void JNICALL
Java_com_captioning_app_whisper_WhisperContext_nativeFreeContext(
        JNIEnv *env, jobject thiz, jlong context_ptr) {

    struct whisper_context *ctx = (struct whisper_context *)(intptr_t)context_ptr;
    if (ctx != NULL) {
        whisper_free(ctx);
        LOGI("Whisper context freed");
    }
}
