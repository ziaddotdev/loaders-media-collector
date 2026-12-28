// Rocky Engine core: the part of the engine that has no Android in it.
//
// Everything here compiles and is tested on a plain JVM, which is what lets the engine be reused
// by another app, or run from a command line, without an Android runtime. Anything that needs the
// platform (a Context, MediaStore, WebView cookies) belongs in :engine, not here.
import java.util.zip.GZIPOutputStream
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
}

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_11)
  }
}

dependencies {
  api(libs.kotlinx.coroutines.core)
  api(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType<Test>().configureEach {
  testLogging { events("failed") }
}
