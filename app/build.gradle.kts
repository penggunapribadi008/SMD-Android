plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Ganti angka ini untuk merilis versi baru; versionCode dihitung otomatis (1.2.3 -> 10203).
val appVersion = "1.0.3"
val appVersionCode = appVersion.split('.').map { it.toInt() }.let { it[0] * 10000 + it[1] * 100 + it[2] }

android {
    namespace = "app.sdm.android"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.sdm.android"
        minSdk = 29
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersion
        // repo tempat rilis diambil untuk auto update; diisi otomatis saat build di GitHub Actions
        resValue("string", "update_repo", System.getenv("GITHUB_REPOSITORY") ?: "")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Tanda tangan rilis: dibaca dari variabel lingkungan (diisi GitHub Secrets oleh workflow).
    // Bila belum diisi, build tetap jalan dengan kunci debug.
    fun env(n: String): String? = System.getenv(n)?.takeIf { it.isNotEmpty() }
    val ksFile = env("SDM_KEYSTORE_FILE")
    signingConfigs {
        if (ksFile != null && File(ksFile).exists()) {
            create("release") {
                storeFile = File(ksFile)
                storePassword = env("SDM_KEYSTORE_PASSWORD")
                keyAlias = env("SDM_KEY_ALIAS") ?: "Smart Download Manager"
                keyPassword = env("SDM_KEY_PASSWORD") ?: env("SDM_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        resValues = true
    }
    packaging {
        // yt-dlp/python/ffmpeg dibundel sebagai pustaka native dan harus diekstrak ke disk
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // yt-dlp + ffmpeg + python di dalam aplikasi
    implementation("io.github.junkfood02.youtubedl-android:library:0.17.2")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.17.2")
}
