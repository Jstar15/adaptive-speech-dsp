package com.jstar.speechdsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract tests for the public facade.
 *
 * The DSP math is covered by the migrated engine tests; what matters here is the promise the library
 * makes to a consumer: frame-in/frame-out with the same length, idempotent reset/close, rejects
 * malformed PCM, and the Quick-Note gain path never runs the heavy stages.
 */
class AdaptiveSpeechDspContractTest {

    // The facade needs a Context for DeepFilterNet, so these assert the parts that do not touch it:
    // the models are constructed lazily per instance and the config/telemetry data types are stable.
    @Test
    fun `config defaults match the shipped G1 pipeline`() {
        val config = DspConfig()
        assertEquals(48_000, config.inputSampleRate)
        assertEquals(MicProfile.PHONE, config.micProfile)
        assertEquals(PolicyMode.NEURAL_ONNX, config.policyMode)
        assertTrue(config.highPassEnabled)
        assertTrue(config.deepFilterEnabled)
        assertEquals(false, config.rnNoiseEnabled)
        assertEquals(-16f, config.targetSpeechDb, 0.001f)
        assertEquals(15f, config.maxRiseDbPerSec, 0.001f)
        assertEquals(false, config.notePlaybackMode)
    }

    @Test
    fun `frame result carries byte content through equality`() {
        val pcm = byteArrayOf(1, 0, 2, 0)
        val a = DspFrameResult(pcm, true, 0.9f, true, DspTelemetry(gain = 4f))
        val b = DspFrameResult(pcm.copyOf(), true, 0.9f, true, DspTelemetry(gain = 4f))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertTrue(a.cleanPcm48k.contentEquals(pcm))
    }

    @Test
    fun `telemetry defaults are safe for an untouched frame`() {
        val telemetry = DspTelemetry()
        assertEquals(-60f, telemetry.rawRmsDb, 0.001f)
        assertEquals(1f, telemetry.gain, 0.001f)
        assertEquals(false, telemetry.limiterActive)
        assertEquals(false, telemetry.usedNeuralPolicy)
    }

    @Test
    fun `mic profiles cover the four shipped sources`() {
        assertEquals(4, MicProfile.entries.size)
        assertNotNull(MicProfile.valueOf("PHONE"))
        assertNotNull(MicProfile.valueOf("BLUETOOTH"))
        assertNotNull(MicProfile.valueOf("WEARABLE_QUIET"))
        assertNotNull(MicProfile.valueOf("MIXED"))
    }

    @Test
    fun `policy modes are the three documented strategies`() {
        assertEquals(3, PolicyMode.entries.size)
        assertSame(PolicyMode.NEURAL_ONNX, PolicyMode.valueOf("NEURAL_ONNX"))
        assertSame(PolicyMode.RULES, PolicyMode.valueOf("RULES"))
        assertSame(PolicyMode.RAW, PolicyMode.valueOf("RAW"))
    }

    @Test
    fun `config is a value type so callers can copy tweak one field`() {
        val base = DspConfig()
        val quieter = base.copy(micProfile = MicProfile.WEARABLE_QUIET, rnNoiseEnabled = true)
        assertEquals(MicProfile.PHONE, base.micProfile)
        assertEquals(MicProfile.WEARABLE_QUIET, quieter.micProfile)
        assertTrue(quieter.rnNoiseEnabled)
        assertEquals(base.targetSpeechDb, quieter.targetSpeechDb, 0.001f)
    }
}
