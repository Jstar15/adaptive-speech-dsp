package com.jstar.speechdsp

import android.content.Context
import java.io.Closeable

/**
 * Neural adaptive speech DSP: raw PCM frames in, ASR-ready PCM frames out.
 *
 * The chain is exactly the one proven on-device in G1-Companion (Pixel 7, Audio Lab):
 *
 * ```
 * HPF 80 Hz -> CausalDereverb -> VocalPresenceEq -> DeepFilterNet3 -> SpeechGatedGainController
 *              (-16 dBFS target, maxRise 15 dB/s, onset snap, tanh soft limiter)
 * ```
 *
 * Per frame the knobs come from one of three sources, in order of preference:
 * 1. [PolicyMode.NEURAL_ONNX]: the bundled 6-output ONNX policy over Silero VAD + causal features;
 * 2. [PolicyMode.RULES]: [AutoAudioEnvironmentEngine]'s rule table (YAMNet scenes);
 * 3. the static values in [DspConfig] (also used when the neural policy fails to load).
 *
 * DeepFilterNet strength is quantised to `0.0 / 0.14 / 0.24 / 0.36` and only changes during pauses
 * (`speechProb < 0.30`): modulating it mid-syllable comb-filters the stream and measurably hurts
 * Google SODA.
 *
 * Thread-safe: [processFrame] is `@Synchronized`, so a producer thread can push frames while the UI
 * thread calls [reset]. Always [close] when done: DeepFilterNet3 alone holds ~100 MB of native state.
 *
 * ```kotlin
 * val dsp = AdaptiveSpeechDsp(context, DspConfig(micProfile = MicProfile.WEARABLE_QUIET))
 * try {
 *     while (recording) {
 *         val frame = dsp.processFrame(readPcm48k())
 *         if (frame.shouldSendToCloud) recognizer.feed(frame.cleanPcm48k)
 *     }
 * } finally {
 *     dsp.close()
 * }
 * ```
 */
class AdaptiveSpeechDsp(
    context: Context,
    private val config: DspConfig = DspConfig()
) : Closeable {

    private val appContext = context.applicationContext

    private val highPass = HighPassFilter().apply { reset() }
    private val dereverb = CausalDereverbFilter()
    private val vocalEq = VocalPresenceEqFilter()
    private val deepFilter = DeepFilterNetHelper(appContext)
    private val rnNoise = RNNoiseHelper()
    private val gainController = SpeechGatedGainController()
    private val neuralEngine = NeuralAdaptiveAudioEngine(appContext)
    private val autoEnv = AutoAudioEnvironmentEngine()

    private var lastFrameAtMs = System.currentTimeMillis()
    private var noiseFloorDb = -60f
    private var speechProb = 0f

    @Volatile
    private var closed = false

    init {
        reset()
    }

    /**
     * Processes one frame of 48 kHz PCM16 mono.
     *
     * The returned frame is the same length as the input (the filters are sample-preserving), unless
     * [DspConfig.notePlaybackMode] is on, in which case only the fixed natural gain is applied.
     */
    @Synchronized
    fun processFrame(pcm48k: ByteArray): DspFrameResult {
        check(!closed) { "AdaptiveSpeechDsp is closed" }
        require(pcm48k.size % 2 == 0) { "PCM16 data must have an even number of bytes" }

        val rawRmsDb = SpeechGatedGainController.computeRmsDb(pcm48k)

        // Quick-note path: a human listens to this later, so no denoiser and no aggressive AGC.
        if (config.notePlaybackMode) {
            val hpf = if (config.highPassEnabled) highPass.process(pcm48k) else pcm48k
            val out = AudioUtils.applyGain(hpf, config.noteGain)
            return DspFrameResult(
                cleanPcm48k = out,
                isSpeechActive = true,
                speechProb = 1f,
                shouldSendToCloud = false,
                telemetry = DspTelemetry(
                    rawRmsDb = rawRmsDb,
                    outRmsDb = SpeechGatedGainController.computeRmsDb(out),
                    noiseFloorDb = noiseFloorDb,
                    gain = config.noteGain,
                    mode = "NOTE_PLAYBACK"
                )
            )
        }

        val neuralDecision = if (config.policyMode == PolicyMode.NEURAL_ONNX &&
            neuralEngine.isReady && !neuralEngine.hasFailed
        ) {
            neuralEngine.evaluateFrame(
                rawPcm48k = pcm48k,
                maxDeepFilterStrength = if (config.deepFilterEnabled) 0.42f else 0f
            )
        } else {
            null
        }
        val useNeural = neuralDecision != null && !neuralDecision.isFallback

        val profile: DspTargetProfile = when {
            useNeural -> neuralDecision!!.profile
            config.policyMode == PolicyMode.RULES -> autoEnv.currentProfile
            else -> DspTargetProfile(
                mode = AudioEnvironmentMode.QUIET_CLEAR,
                highPassEnabled = config.highPassEnabled,
                deepFilterEnabled = config.deepFilterEnabled,
                deepFilterStrength = 0.24f,
                rnNoiseEnabled = config.rnNoiseEnabled
            )
        }

        // --- the proven chain, in this exact order ------------------------------------------------
        val hpfOut = if (config.highPassEnabled && profile.highPassEnabled) highPass.process(pcm48k) else pcm48k
        val dereverbOut = if (useNeural && neuralDecision!!.dereverbStrength > 0.01f) {
            dereverb.process(hpfOut, strength = neuralDecision.dereverbStrength)
        } else {
            hpfOut
        }
        val eqOut = if (useNeural && neuralDecision!!.vocalEqMix > 0.01f) {
            vocalEq.process(dereverbOut, neuralDecision.vocalEqMix)
        } else {
            dereverbOut
        }
        val filtered = if (profile.deepFilterEnabled) {
            runCatching { deepFilter.process(eqOut, profile.deepFilterStrength) }.getOrElse { eqOut }
        } else {
            eqOut
        }
        val noiseFree = if (profile.rnNoiseEnabled) {
            runCatching { rnNoise.process(filtered) }.getOrElse { filtered }
        } else {
            filtered
        }

        val nowMs = System.currentTimeMillis()
        val dtSec = ((nowMs - lastFrameAtMs).coerceIn(10L, 250L)) / 1000f
        lastFrameAtMs = nowMs

        // Without the neural policy there is no Silero score; YAMNet is polled separately by the caller.
        speechProb = if (useNeural) neuralDecision!!.sileroSpeechProb else RULES_SPEECH_PROB
        val postFilterRmsDb = SpeechGatedGainController.computeRmsDb(noiseFree)

        val gain = gainController.updateGain(
            rawRmsDb = rawRmsDb,
            postFilterRmsDb = postFilterRmsDb,
            noiseFloorDb = noiseFloorDb,
            speechProb = speechProb,
            dtSeconds = dtSec,
            targetSpeechDbOverride = if (useNeural) neuralDecision!!.targetSpeechDb else config.targetSpeechDb,
            requireSpeechProbGate = false,
            maxRiseDbPerSecOverride = config.maxRiseDPerSecCompat()
        )
        val out = gainController.applyGainAndSoftLimit(noiseFree, gain)
        if (useNeural) {
            neuralEngine.recordPostFilterFeedback(postFilterRmsDb, gainController.lastLimiterActive)
        }

        val limiter = gainController.lastLimiterActive
        updateNoiseFloor(rawRmsDb, limiter)

        return DspFrameResult(
            cleanPcm48k = out,
            isSpeechActive = speechProb >= SPEECH_ACTIVE_THRESHOLD,
            speechProb = speechProb,
            shouldSendToCloud = speechProb >= CLOUD_GATE_THRESHOLD,
            telemetry = DspTelemetry(
                rawRmsDb = rawRmsDb,
                outRmsDb = SpeechGatedGainController.computeRmsDb(out),
                noiseFloorDb = noiseFloorDb,
                gain = gain,
                limiterActive = limiter,
                mode = profile.mode.name,
                deepFilterStrength = profile.deepFilterStrength,
                dereverbStrength = if (useNeural) neuralDecision!!.dereverbStrength else 0f,
                vocalEqMix = if (useNeural) neuralDecision!!.vocalEqMix else 0f,
                usedNeuralPolicy = useNeural,
                inferMs = if (useNeural) neuralDecision!!.inferMs else 0f
            )
        )
    }

    /** Clears every filter and detector. Safe to call at any time; the next frame starts clean. */
    @Synchronized
    fun reset() {
        highPass.reset()
        dereverb.reset()
        vocalEq.reset()
        gainController.reset(config.micProfile)
        neuralEngine.reset(config.micProfile)
        autoEnv.reset()
        lastFrameAtMs = System.currentTimeMillis()
        noiseFloorDb = -60f
        speechProb = 0f
    }

    /** Releases the native model state. Idempotent. */
    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching { neuralEngine.release() }
        runCatching { deepFilter.release() }
        runCatching { rnNoise.release() }
    }

    private fun updateNoiseFloor(rawRmsDb: Float, limiterActive: Boolean) {
        // Fast down, slow up: a noisy room must not raise the floor during speech.
        noiseFloorDb = if (rawRmsDb < noiseFloorDb) {
            rawRmsDb
        } else {
            noiseFloorDb + (rawRmsDb - noiseFloorDb) * NOISE_FLOOR_RISE_COEFF
        }
    }

    private fun DspTargetProfile.sileroProbFallback(): Float = 1f

    private fun DspConfig.maxRiseDPerSecCompat(): Float = maxRiseDbPerSec

    companion object {
        /** Speech is considered active above this probability. */
        const val SPEECH_ACTIVE_THRESHOLD = 0.45f

        /** Cloud recognisers only get frames that pass this probability (cost saving). */
        const val CLOUD_GATE_THRESHOLD = 0.50f

        private const val NOISE_FLOOR_RISE_COEFF = 0.02f

        /** Fallback speech probability when the neural policy is off (rule mode assumes speech). */
        private const val RULES_SPEECH_PROB = 0.9f
    }
}
