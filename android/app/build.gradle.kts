import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // AGP 9+: Kotlin support is built in, the org.jetbrains.kotlin.android plugin must not be applied.
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jarvis.ai"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.jarvis.ai"
        minSdk = 30          // Android 11+: API 31-34 calls are SDK-guarded with fallbacks (lint NewApi clean at 30)
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-dev"
    }

    // The test phone (and most modern phones) are arm64-v8a only; shipping only that ABI keeps the
    // sideload APK at ~half the universal size instead of carrying x86/x86_64/armeabi libraries too.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            // R8 is left off until the keep rules have been tested on a device.
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        // AGP 9 always generates lint reports; the old textReport/textOutput DSL is removed.
        abortOnError = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// On-device AI (LiteRT-LM) is opt-in: it needs a newer Kotlin than the one pinned in libs.versions.toml and has never been compiled
// here. With `-PenableLiteRt=true` (or enableLiteRt=true in gradle.properties) the real engine in src/litert replaces the empty one in
// src/noLocal. See docs/ai/LOCAL_MODELS.md for the steps.
val enableLiteRt = providers.gradleProperty("enableLiteRt").orNull == "true"
val localEngineSrcDir = if (enableLiteRt) "src/litert/java" else "src/noLocal/java"
android.sourceSets.getByName("main").java.directories.add(localEngineSrcDir)
android.sourceSets.getByName("main").kotlin.directories.add(localEngineSrcDir)

dependencies {
    implementation(project(":core"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    // Hands-free: offline wake word with no account or key. Vosk calls its native code through JNA, which ships as an Android library.
    implementation(libs.vosk.android)
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    // Reading the offline library: its content blocks are zstd (current Kiwix files) or xz (older ones). zstd ships as an Android library with its native code.
    implementation("com.github.luben:zstd-jni:${libs.versions.zstdJni.get()}@aar")
    implementation(libs.xz)

    if (enableLiteRt) implementation(libs.litertlm)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
