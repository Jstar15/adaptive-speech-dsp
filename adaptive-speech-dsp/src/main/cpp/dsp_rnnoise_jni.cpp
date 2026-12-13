// JNI surface for the bundled RNNoise denoiser, compiled into libdsp_rnnoise.so.
//
// Kept deliberately tiny: three functions that mirror the Kotlin `SpeechDspNative` object. G1-Companion
// used to host these inside its LC3 library; the DSP library owns them now so consumers get RNNoise
// without shipping the glasses codec.
#include <jni.h>
#include <android/log.h>

extern "C" {
#include "rnnoise.h"
}

#define LOG_TAG "SpeechDspRnNoise"

extern "C" JNIEXPORT jlong JNICALL
Java_com_jstar_speechdsp_SpeechDspNative_createRnNoiseState(JNIEnv *env, jclass clazz) {
    return (jlong) rnnoise_create(NULL);
}

extern "C" JNIEXPORT void JNICALL
Java_com_jstar_speechdsp_SpeechDspNative_destroyRnNoiseState(JNIEnv *env, jclass clazz, jlong st) {
    if (st != 0) {
        rnnoise_destroy((DenoiseState *) st);
    }
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_jstar_speechdsp_SpeechDspNative_processRnNoise(JNIEnv *env, jclass clazz, jlong st,
                                                        jfloatArray input) {
    if (st == 0 || input == nullptr) {
        return input;
    }

    // rnnoise_process_frame always reads and writes rnnoise_get_frame_size() floats. A shorter array
    // was a silent heap overflow in the original app-side copy, so the length is checked here.
    const int frameSize = rnnoise_get_frame_size();
    const jsize inputLength = env->GetArrayLength(input);
    if (frameSize <= 0 || inputLength < frameSize) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG,
                            "input of %d floats is smaller than the %d-sample frame",
                            static_cast<int>(inputLength), frameSize);
        return input;
    }

    jfloat *samples = env->GetFloatArrayElements(input, nullptr);
    if (samples == nullptr) {
        return input;
    }
    rnnoise_process_frame((DenoiseState *) st, samples, samples);
    env->ReleaseFloatArrayElements(input, samples, 0);
    return input;
}
