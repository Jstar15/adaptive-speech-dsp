package com.jstar.speechdsp

/**
 * Where the audio comes from.
 *
 * Each profile maps to its own gain calibration: a glasses BLE microphone sits ~20 dB quieter than a
 * phone microphone and needs a much higher ceiling before the -16 dBFS target is reachable, while a
 * Bluetooth headset sits in between.
 */
enum class MicProfile {
    /** Built-in phone microphone, or digital PCM piped from another source. */
    PHONE,

    /** Bluetooth headset/HFP microphone (band-limited above ~3.4 kHz). */
    BLUETOOTH,

    /** Smart-glasses / wearable microphone over a low-bitrate codec (quiet, hissy floor). */
    WEARABLE_QUIET,

    /** Two sources mixed together (glasses + phone/Bluetooth). */
    MIXED
}

/** How the per-frame DSP parameters are chosen. */
enum class PolicyMode {
    /** 6-knob ONNX policy over causal features + Silero VAD + YAMNet scene scores (default). */
    NEURAL_ONNX,

    /** Rule-based environment mapping, no neural inference. */
    RULES,

    /** No adaptive filtering: the configured static profile only (used for A/B baselines). */
    RAW
}

/**
 * Configuration for [AdaptiveSpeechDsp].
 *
 * The defaults are the settings G1-Companion ships to Pixel 7 users: neural policy, DeepFilterNet3 on
 * top of the causal chain, -16 dBFS speech target and a 15 dB/s rise limit.
 */
data class DspConfig(
    /** Input PCM sample rate. 48 kHz is what Android's AudioRecord and the G1 codec deliver. */
    val inputSampleRate: Int = 48_000,
    /** Microphone profile deciding the AGC calibration. */
    val micProfile: MicProfile = MicProfile.PHONE,
    /** Which policy drives the per-frame knobs. */
    val policyMode: PolicyMode = PolicyMode.NEURAL_ONNX,
    /** High-pass at 80 Hz (removes rumble/handling noise). */
    val highPassEnabled: Boolean = true,
    /** DeepFilterNet3 denoising. */
    val deepFilterEnabled: Boolean = true,
    /** RNNoise denoising; off by default (it smears Thai consonants after DeepFilterNet3). */
    val rnNoiseEnabled: Boolean = false,
    /** Target speech level in dBFS for the gated AGC. */
    val targetSpeechDb: Float = -16f,
    /** Maximum gain rise per second; 15 dB/s is the shipped value. */
    val maxRiseDbPerSec: Float = 15f,
    /**
     * Quick-note style playback: bypasses the aggressive stages and applies a fixed 3x natural gain,
     * because the output is listened to by a human rather than an ASR engine.
     */
    val notePlaybackMode: Boolean = false,
    /** Fixed gain used when [notePlaybackMode] is on. */
    val noteGain: Float = 3.0f
)
