# adaptive-speech-dsp

Neural adaptive speech DSP for Android: a raw PCM stream in, recogniser-ready PCM out.

Most Android ASR setups feed the microphone straight into the recogniser and fall apart in cafés,
streets, reverb, or on quiet Bluetooth/wearable mics. This library is the pipeline G1-Companion shipped
to Pixel 7 users, packaged so any voice app can drop it in.

```
HPF 80 Hz -> CausalDereverb -> VocalPresenceEq -> DeepFilterNet3 -> SpeechGatedGainController
             (-16 dBFS target, maxRise 15 dB/s, onset snap, tanh soft limiter)
```

Per frame the filter strengths come from a 6-output ONNX policy over Silero VAD + causal features
(`NEURAL_ONNX`), from a rule table fed by YAMNet (`RULES`), or straight from your config (`RAW`).
DeepFilterNet strength is quantised to `0.0 / 0.14 / 0.24 / 0.36` and only changes during pauses:
modulating it mid-syllable comb-filters the stream and measurably hurts Google SODA.

## Install

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenLocal()          // while developing against a local publish
        maven("https://jitpack.io")
        google(); mavenCentral()
    }
}

// app/build.gradle.kts
dependencies {
    implementation("com.github.Jstar15:adaptive-speech-dsp:1.0.0")
}
```

## 10-line drop-in

```kotlin
val dsp = AdaptiveSpeechDsp(context, DspConfig(micProfile = MicProfile.WEARABLE_QUIET))
try {
    while (recording) {
        val frame = dsp.processFrame(readPcm48k())      // PCM16 mono, 48 kHz
        if (frame.shouldSendToCloud) recognizer.feed(frame.cleanPcm48k)
    }
} finally {
    dsp.close()                                        // frees ~100 MB of native model state
}
```

## API

| Type | What it does |
|---|---|
| `AdaptiveSpeechDsp(context, config)` | `processFrame(pcm48k): DspFrameResult`, `reset()`, `close()`; thread-safe |
| `DspConfig` | input rate, `MicProfile`, `PolicyMode`, HPF/DF/RNNoise toggles, target dBFS, rise limit, `notePlaybackMode` |
| `DspFrameResult` | `cleanPcm48k`, `isSpeechActive`, `speechProb`, `shouldSendToCloud`, `telemetry` |
| `DspTelemetry` | raw/out dBFS, noise floor, gain, limiter flag, active mode and knobs |
| `MicProfile` | `PHONE`, `BLUETOOTH`, `WEARABLE_QUIET`, `MIXED` (each has its own gain calibration) |
| `PolicyMode` | `NEURAL_ONNX`, `RULES`, `RAW` |

`notePlaybackMode` is for recordings a human listens to later (voice notes): it skips the denoisers and
applies a fixed 3x natural gain instead of the -16 dBFS speech target.

## Benchmarks (Pixel 7, Thai short-phrase probe)

| Mode | CER | Deletions | Latency |
|---|---|---|---|
| Raw microphone | 8.51% | 16 / 12 phrases | — |
| **This pipeline** | **4.38%** | **0 / 12 phrases** | **≤ 3.0 ms / 100 ms frame** |

Hard-stress sets (Thai drama, café, busy street) measured `+26.3%` over raw on the Set 4 hard-stress
suite. The latency figure is the per-frame DSP cost on a Pixel 7 (Silero + policy + DeepFilterNet3 + AGC).

## Requirements

- `minSdk 28`, `compileSdk 35`, Kotlin 1.9+, AndroidX.
- `arm64-v8a` native libraries (`libdsp_rnnoise.so`); ONNX Runtime ships its own arm64 runtime.
- ONNX Runtime is exposed as `api` so a consumer can share one runtime instance; if you also use
  `sherpa-onnx`, use its static-linked AAR to avoid two `libonnxruntime.so` copies.

## Licence

MIT. RNNoise is BSD-3-Clause (see `src/main/cpp/rnnoise`).
