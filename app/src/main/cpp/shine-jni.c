#include <jni.h>
#include <android/log.h>
#include <stdlib.h>
#include <string.h>
#include "layer3.h"

#define TAG "ShineJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

JNIEXPORT jbyteArray JNICALL
Java_com_captioning_app_media_Mp3Encoder_nativeEncode(
        JNIEnv *env, jobject thiz,
        jshortArray pcm_data, jint sample_rate, jint channels, jint bitrate) {

    jsize pcm_length = (*env)->GetArrayLength(env, pcm_data);
    jshort *pcm = (*env)->GetShortArrayElements(env, pcm_data, NULL);
    if (pcm == NULL) {
        LOGE("Failed to get PCM array elements");
        return NULL;
    }

    LOGI("Encoding MP3: %d samples, %d Hz, %d ch, %d kbps", pcm_length, sample_rate, channels, bitrate);

    // Configure shine
    shine_config_t config;
    shine_set_config_mpeg_defaults(&config.mpeg);
    config.mpeg.bitr = bitrate;
    config.mpeg.emph = NONE;
    config.mpeg.original = 1;
    config.mpeg.copyright = 0;
    config.wave.samplerate = sample_rate;
    config.wave.channels = (enum channels)(channels == 1 ? MONO : JOINT_STEREO);

    // Check if sample rate is supported
    if (shine_check_config(config.wave.samplerate, config.mpeg.bitr) < 0) {
        LOGE("Unsupported sample rate/bitrate combination: %d Hz / %d kbps", sample_rate, bitrate);
        (*env)->ReleaseShortArrayElements(env, pcm_data, pcm, 0);
        return NULL;
    }

    shine_t s = shine_initialise(&config);
    if (s == NULL) {
        LOGE("Failed to initialize shine encoder");
        (*env)->ReleaseShortArrayElements(env, pcm_data, pcm, 0);
        return NULL;
    }

    int samples_per_pass = shine_samples_per_pass(s);
    LOGI("Samples per pass: %d", samples_per_pass);

    // Estimate output size (MP3 is typically ~10:1 compression ratio)
    size_t mp3_buf_size = (size_t)(pcm_length * 2 / 8) + 16384;
    unsigned char *mp3_buf = (unsigned char *)malloc(mp3_buf_size);
    size_t mp3_offset = 0;

    int total_samples = pcm_length / channels;
    int offset = 0;

    while (offset < total_samples) {
        int remaining = total_samples - offset;
        int chunk = remaining < samples_per_pass ? remaining : samples_per_pass;

        // Prepare buffer for shine
        int16_t *buffer[2];
        int16_t mono_buf[samples_per_pass];
        int16_t left_buf[samples_per_pass];
        int16_t right_buf[samples_per_pass];

        if (channels == 1) {
            // Mono: pad with zeros if last chunk is smaller
            memset(mono_buf, 0, samples_per_pass * sizeof(int16_t));
            memcpy(mono_buf, pcm + offset, chunk * sizeof(int16_t));
            buffer[0] = mono_buf;
            buffer[1] = mono_buf;
        } else {
            // Stereo: de-interleave
            memset(left_buf, 0, samples_per_pass * sizeof(int16_t));
            memset(right_buf, 0, samples_per_pass * sizeof(int16_t));
            for (int i = 0; i < chunk; i++) {
                left_buf[i] = pcm[(offset + i) * 2];
                right_buf[i] = pcm[(offset + i) * 2 + 1];
            }
            buffer[0] = left_buf;
            buffer[1] = right_buf;
        }

        int written = 0;
        unsigned char *data = shine_encode_buffer(s, buffer, &written);

        if (written > 0 && data != NULL) {
            // Grow buffer if needed
            while (mp3_offset + written > mp3_buf_size) {
                mp3_buf_size *= 2;
                mp3_buf = (unsigned char *)realloc(mp3_buf, mp3_buf_size);
            }
            memcpy(mp3_buf + mp3_offset, data, written);
            mp3_offset += written;
        }

        offset += chunk;
    }

    // Flush remaining data
    int flushed = 0;
    unsigned char *flush_data = shine_flush(s, &flushed);
    if (flushed > 0 && flush_data != NULL) {
        while (mp3_offset + flushed > mp3_buf_size) {
            mp3_buf_size *= 2;
            mp3_buf = (unsigned char *)realloc(mp3_buf, mp3_buf_size);
        }
        memcpy(mp3_buf + mp3_offset, flush_data, flushed);
        mp3_offset += flushed;
    }

    shine_close(s);
    (*env)->ReleaseShortArrayElements(env, pcm_data, pcm, 0);

    LOGI("MP3 encoding complete: %zu bytes", mp3_offset);

    // Create Java byte array with the MP3 data
    jbyteArray result = (*env)->NewByteArray(env, (jsize)mp3_offset);
    if (result != NULL) {
        (*env)->SetByteArrayRegion(env, result, 0, (jsize)mp3_offset, (jbyte *)mp3_buf);
    }

    free(mp3_buf);
    return result;
}
