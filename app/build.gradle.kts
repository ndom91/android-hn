import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing from env vars (CI) or local.properties; see AGENTS.md.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val releaseSigning = mapOf(
    "storeFile" to "HN2_RELEASE_KEYSTORE",
    "storePassword" to "HN2_RELEASE_STORE_PASSWORD",
    "keyAlias" to "HN2_RELEASE_KEY_ALIAS",
    "keyPassword" to "HN2_RELEASE_KEY_PASSWORD",
).mapValues { (key, env) -> System.getenv(env) ?: localProps.getProperty("hn2.release.$key") }

val gitCommit: String = providers.exec {
    commandLine("git", "rev-parse", "--short=7", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim().ifEmpty { "dev" }

android {
    namespace = "app.hn2"
    // Compose 1.13 (material3 1.5) needs API 37.1 and AGP 9.1+.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.hn2"
        minSdk = 26
        targetSdk = 35
        // Static literals: F-Droid reads them from source at each tag. Raise both for a release
        // (versionCode by at least 1); CI releases whenever versionName has no v<versionName> tag yet.
        versionCode = 68
        versionName = "0.2.7"
        // Shown in Settings. Read from git rather than CI env so every builder (CI, F-Droid, local)
        // embeds the same value for the same commit, which reproducible builds need.
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
    }

    // full: everything, including the Piper and Kokoro voices on sherpa-onnx (GitHub releases).
    // fdroid: no sherpa-onnx, whose prebuilt native libraries F-Droid can't build; system voices only.
    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("Boolean", "NEURAL_VOICES", "true")
            // sherpa-onnx's native voices are only shipped for 64-bit ARM: every recent phone, and
            // emulators on Apple Silicon. Other ABIs would add about 30 MB each.
            ndk { abiFilters += "arm64-v8a" }
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("Boolean", "NEURAL_VOICES", "false")
        }
    }

    packaging {
        jniLibs {
            // Only the JNI library and ONNX Runtime are loaded; the C and C++ APIs are for native callers.
            excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
            // Compress the native libraries in the APK: a much smaller download, unpacked on install.
            useLegacyPackaging = true
        }
    }

    signingConfigs {
        getByName("debug") {
            // CI signs every build with the same key so new APKs install over old ones.
            System.getenv("HN2_DEBUG_KEYSTORE")?.let { storeFile = file(it) }
        }
        // Only when every value is set; otherwise assembleRelease builds an unsigned APK
        // (F-Droid signs with its own key).
        if (releaseSigning.values.all { !it.isNullOrBlank() }) {
            create("release") {
                storeFile = file(releaseSigning.getValue("storeFile")!!)
                storePassword = releaseSigning["storePassword"]
                keyAlias = releaseSigning["keyAlias"]
                keyPassword = releaseSigning["keyPassword"]
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release build; its label comes from src/debug/res.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // AGP otherwise puts an encrypted dependency list, readable only by Google Play, in the APK
    // signing block. F-Droid's scanner rejects APKs that carry it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// AGP 9 compiles Kotlin itself; the compose and serialization plugins pick the Kotlin version.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)

    implementation(libs.glance.appwidget)
    implementation(libs.work.runtime.ktx)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    // Fetched by scripts/fetch-sherpa.sh, not kept in git.
    "fullImplementation"(files("libs/sherpa-onnx-1.13.8.aar"))
    "fullImplementation"(libs.commons.compress)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
