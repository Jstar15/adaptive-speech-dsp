# Consumer rules for `com.github.Jstar15:adaptive-speech-dsp`.
#
# The ONNX/TFLite models are loaded by name from the AAR's assets, and RNNoise is called through JNI,
# so a consuming app's R8 pass must not strip the entry points. ProGuard rules use `#` comments only.

# Public API surface: consumers call these directly and the names appear in logs.
-keep class com.jstar.speechdsp.AdaptiveSpeechDsp { public *; }
-keep class com.jstar.speechdsp.DspConfig { *; }
-keep class com.jstar.speechdsp.DspFrameResult { *; }
-keep class com.jstar.speechdsp.DspTelemetry { *; }
-keep class com.jstar.speechdsp.MicProfile { *; }
-keep class com.jstar.speechdsp.PolicyMode { *; }

# JNI bridge: native methods and the class holding them must survive.
-keep class com.jstar.speechdsp.SpeechDspNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ONNX Runtime / TFLite reflection over model metadata.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
