plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("maven-publish")
}

/**
 * Standalone neural adaptive speech DSP.
 *
 * Everything here is audio-in / audio-out: no BLE, no Compose, no ASR engines. Consumers get the same
 * filter chain G1-Companion ships (HPF 80 Hz -> causal dereverb -> vocal-presence EQ -> DeepFilterNet3
 * -> speech-gated AGC with a tanh limiter) behind one `AdaptiveSpeechDsp` facade.
 */
android {
    namespace = "com.jstar.speechdsp"
    compileSdk = 35

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            // The bundled native pieces (RNNoise) only need the modern ABI; ONNX Runtime ships its
            // own arm64 build and G1-Companion splits on arm64-v8a.
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // ONNX Runtime: DeepFilterNet3, Silero VAD v5 and the 6-knob adaptive policy.
    api("com.microsoft.onnxruntime:onnxruntime-android:1.19.0")
    // YAMNet scene classification.
    implementation("org.tensorflow:tensorflow-lite-task-audio:0.4.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.github.Jstar15"
            artifactId = "adaptive-speech-dsp"
            version = "1.0.0"
            afterEvaluate { from(components["release"]) }
            pom {
                name.set("adaptive-speech-dsp")
                description.set(
                    "Neural adaptive speech DSP for Android: DeepFilterNet3 + Silero VAD + " +
                        "speech-gated AGC behind a single frame-in/frame-out facade."
                )
                url.set("https://github.com/Jstar15/adaptive-speech-dsp")
                licenses {
                    license {
                        name.set("MIT")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                scm {
                    url.set("https://github.com/Jstar15/adaptive-speech-dsp")
                }
            }
        }
    }
}
