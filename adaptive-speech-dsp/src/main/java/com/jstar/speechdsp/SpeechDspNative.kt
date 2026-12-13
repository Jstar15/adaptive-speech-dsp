package com.jstar.speechdsp

/**
 * JNI bridge to the bundled RNNoise denoiser (`libdsp_rnnoise.so`).
 *
 * Loaded lazily so a consumer that never enables RNNoise still works if the native library is missing
 * for an ABI — the Kotlin helpers already fall back to the un-denoised frame on any failure.
 */
internal object SpeechDspNative {

    @Volatile
    private var loaded: Boolean? = null

    // Runs before any `external` call can be reached: the object initialiser loads the .so once.
    init {
        isAvailable()
    }

    fun isAvailable(): Boolean {
        loaded?.let { return it }
        val ok = runCatching { System.loadLibrary("dsp_rnnoise") }.isSuccess
        loaded = ok
        return ok
    }

    /** Legacy name used by the RNNoise helper; returns false when the .so is not present. */
    fun ensureLoaded(): Boolean = isAvailable()

    external fun createRnNoiseState(): Long

    external fun destroyRnNoiseState(state: Long)

    external fun processRnNoise(state: Long, samples: FloatArray): FloatArray
}
