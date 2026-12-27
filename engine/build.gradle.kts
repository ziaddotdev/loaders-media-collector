// Rocky Engine, Android side: the adapter the platform needs, plus the engine pieces that cannot
// be written without it (the yt-dlp process the library owns, FFmpeg binaries from the APK,
// MediaStore, WebView cookies, the network monitor).
//
// The contracts and the rules live in :engine-core and are tested on a JVM. Keep this module thin:
// it wires the platform to those contracts, and nothing here should be needed by the core.
plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.loadz.engine.platform"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  buildFeatures {
    buildConfig = false
  }

  testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
  api(project(":engine-core"))

  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)
  implementation(libs.androidx.core.ktx)
  implementation(libs.youtubedl.android.library)
  implementation(libs.youtubedl.android.ffmpeg)

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
}
