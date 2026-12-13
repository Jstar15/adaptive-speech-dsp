package com.jstar.speechdsp

/**
 * What one processed frame produced.
 *
 * @property cleanPcm48k PCM16 mono at the input sample rate, after the filter chain and gain.
 * @property isSpeechActive Silero/YAMNet speech decision for this frame (with the gate's hangover).
 * @property speechProb Speech probability in `0f..1f`.
 * @property shouldSendToCloud True when a cloud recogniser would be charged for this frame: speech is
 * active and the pre-roll gate is open.
 * @property telemetry Levels and knobs for the current frame, for diagnostics overlays.
 */
data class DspFrameResult(
    val cleanPcm48k: ByteArray,
    val isSpeechActive: Boolean,
    val speechProb: Float,
    val shouldSendToCloud: Boolean,
    val telemetry: DspTelemetry
) {
    // ByteArray needs explicit equality; these frames are compared in tests.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DspFrameResult) return false
        return cleanPcm48k.contentEquals(other.cleanPcm48k) &&
            isSpeechActive == other.isSpeechActive &&
            speechProb == other.speechProb &&
            shouldSendToCloud == other.shouldSendToCloud &&
            telemetry == other.telemetry
    }

    override fun hashCode(): Int {
        var result = cleanPcm48k.contentHashCode()
        result = 31 * result + isSpeechActive.hashCode()
        result = 31 * result + speechProb.hashCode()
        result = 31 * result + shouldSendToCloud.hashCode()
        result = 31 * result + telemetry.hashCode()
        return result
    }
}

/**
 * Per-frame diagnostics. Deliberately plain data: no Android types, cheap to log or plot.
 *
 * @property rawRmsDb Level of the incoming frame (dBFS).
 * @property outRmsDb Level after filtering and gain (dBFS).
 * @property noiseFloorDb Tracked noise floor used by the gate and the AGC.
 * @property gain Applied linear gain.
 * @property limiterActive True when the tanh limiter engaged on this frame.
 * @property mode Name of the active environment profile (`QUIET_CLEAR`, `NOISY`, ...).
 * @property deepFilterStrength Active DeepFilterNet3 strength (`0.0 / 0.14 / 0.24 / 0.36` bands).
 * @property dereverbStrength Active dereverb strength.
 * @property vocalEqMix Active vocal-presence EQ mix.
 * @property usedNeuralPolicy True when the ONNX policy produced this frame's knobs.
 * @property inferMs Policy inference time for the frame.
 */
data class DspTelemetry(
    val rawRmsDb: Float = -60f,
    val outRmsDb: Float = -60f,
    val noiseFloorDb: Float = -60f,
    val gain: Float = 1f,
    val limiterActive: Boolean = false,
    val mode: String = "UNKNOWN",
    val deepFilterStrength: Float = 0f,
    val dereverbStrength: Float = 0f,
    val vocalEqMix: Float = 0f,
    val usedNeuralPolicy: Boolean = false,
    val inferMs: Float = 0f
)
