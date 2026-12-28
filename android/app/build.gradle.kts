import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val tgApiId = localProps.getProperty("TELEGRAM_API_ID")?.trim()?.toIntOrNull() ?: 0
val tgApiHash = localProps.getProperty("TELEGRAM_API_HASH")?.trim()?.replace("\"", "") ?: ""

android {
    namespace = "com.hifi.dacplayer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hifi.dacplayer"
        minSdk = 26     // Android 8.0 — USB Host APIs stable
        targetSdk = 35
        versionCode = 35
        versionName = "0.7.1-alpha"
        base.archivesName.set("KAIROPlayer")
        buildConfigField("int", "TELEGRAM_API_ID", tgApiId.toString())
        buildConfigField("String", "TELEGRAM_API_HASH", "\"$tgApiHash\"")

        externalNativeBuild {
            cmake {
                cppFlags("-std=c++20", "-fno-exceptions", "-fno-rtti")
                arguments(
                    "-DANDROID_STL=c++_static",
                    "-DANDROID_TOOLCHAIN=clang",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                )
            }
        }
    }

    // CMake build configuration — apunta al CMakeLists.txt nativo
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            // Excluye ABIs sin librería propia libhifi_native.so (recorta 38.79 MB del APK universal)
            excludes += listOf("lib/x86/**", "lib/armeabi-v7a/**")
        }
    }

    signingConfigs {
        val ksPath = System.getenv("KAIRO_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank()) {
            create("releaseEnv") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KAIRO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KAIRO_KEY_ALIAS")
                keyPassword = System.getenv("KAIRO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("releaseEnv")
                ?: signingConfigs.getByName("debug")
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Compose BOM — single version source of truth
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // MediaBrowserServiceCompat + MediaSessionCompat (Android Auto & MediaStyle)
    implementation("androidx.media:media:1.7.0")

    // Media3 ExoPlayer — motor robusto para Radio en vivo (Icecast/Shoutcast, AAC+, MP3, FLAC, OGG, HLS)
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")

    // TDLib (MTProto) prebuilt multi-ABI AAR + Kotlin Coroutines wrapper
    implementation("io.github.tdlib-android:core:0.1.7")
    implementation("io.github.tdlib-android:ktx:0.1.7")

    // Unit tests (Design System Guard)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
