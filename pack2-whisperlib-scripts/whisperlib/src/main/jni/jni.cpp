// SPDX-License-Identifier: GPL-3.0-only
// Hero Keyboard JNI bridge to whisper.cpp (MIT). Audio and transcripts are
// processed in memory only and never logged.
#include <jni.h>
#include <string>
#include <vector>
#include <android/log.h>
#include "whisper.h"

#define TAG "HeroWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_hero_ledger_whisper_WhisperEngine_nativeInit(JNIEnv *env, jobject, jstring modelPath) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    if (!path) return 0;
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(modelPath, path);
    if (!ctx) LOGI("model init failed");
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_hero_ledger_whisper_WhisperEngine_nativeFree(JNIEnv *, jobject, jlong ptr) {
    if (ptr) whisper_free(reinterpret_cast<whisper_context *>(ptr));
}

// Returns transcript text, or null on error. Language is forced to Arabic;
// the Egyptian ACFT model keeps English technical words inside Arabic speech.
JNIEXPORT jstring JNICALL
Java_com_hero_ledger_whisper_WhisperEngine_nativeTranscribe(
        JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jint threads,
        jint beamSize, jint audioCtx) {
    if (!ptr || !samples) return nullptr;
    auto *ctx = reinterpret_cast<whisper_context *>(ptr);
    const jsize n = env->GetArrayLength(samples);
    if (n < 1600) return env->NewStringUTF(""); // < 0.1s
    std::vector<float> pcm(n);
    env->GetFloatArrayRegion(samples, 0, n, pcm.data());

    whisper_full_params params = whisper_full_default_params(
            beamSize > 1 ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    params.n_threads = threads > 0 ? threads : 4;
    params.language = "ar";
    params.detect_language = false;
    params.translate = false;
    params.no_context = true;
    params.no_timestamps = true;
    params.single_segment = true;
    params.print_special = false;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.suppress_blank = true;
    params.suppress_nst = true;
    params.temperature = 0.0f;
    params.temperature_inc = 0.2f; // fallback rescues repetition loops
    params.no_speech_thold = 0.6f;
    params.audio_ctx = audioCtx; // 0 = full context (max accuracy); ACFT tolerates smaller
    params.beam_search.beam_size = beamSize > 1 ? beamSize : 5;
    params.greedy.best_of = 5;
    params.max_tokens = 0;

    const int rc = whisper_full(ctx, params, pcm.data(), n);
    if (rc != 0) {
        LOGI("whisper_full failed rc=%d", rc);
        return nullptr;
    }
    std::string out;
    const int segments = whisper_full_n_segments(ctx);
    for (int i = 0; i < segments; ++i) {
        const char *text = whisper_full_get_segment_text(ctx, i);
        if (text) out += text;
    }
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_hero_ledger_whisper_WhisperEngine_nativeSystemInfo(JNIEnv *env, jobject) {
    return env->NewStringUTF(whisper_print_system_info());
}

} // extern "C"
