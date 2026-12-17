plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Short git SHA + dirty marker, resolved once per build invocation. Shown in the
// About card so it's obvious whether the installed APK matches HEAD.
fun gitRevision(): String {
    // Bypass git's "dubious ownership" refusal when the repo is bind-mounted
    // into the build container (host uid != container root uid).
    fun git(vararg args: String): String = try {
        providers.exec {
            commandLine(listOf("git", "-c", "safe.directory=*") + args)
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    } catch (_: Exception) { "" }

    val sha = git("rev-parse", "--short", "HEAD").ifBlank { return "unknown" }
    val dirty = git("status", "--porcelain").isNotBlank()
    return if (dirty) "$sha-dirty" else sha
}

// Signing key, passed in by the ./freedrift wrapper. Without it, debug builds
// use the default debug key and release builds are unsigned.
val keystorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull

android {
    namespace = "io.github.viyh.freedrift"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.viyh.freedrift"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.2.0"
        buildConfigField("String", "GIT_REVISION", "\"${gitRevision()}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    signingConfigs {
        if (keystorePath != null) {
            create("app") {
                storeFile = file(keystorePath)
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull ?: storePassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // The same key as release builds, so either installs over the other.
            signingConfigs.findByName("app")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            // Resource shrinking needs its own big JVM pass on top of R8.
            // Skip it: the code minifier does the heavy lifting anyway.
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("app")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-service:2.11.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-common:1.11.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("sh.calvin.reorderable:reorderable:3.1.0")
}
