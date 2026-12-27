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

// The adult-host list is committed once, as UT1 publishes it: plain text, one host per line.
// The build compresses it into the resources so the APK carries 5MB instead of 16MB, and so there is
// only ever one copy of the data in the repository. The engine reads the compressed form.
val adultBlocklistSource = layout.projectDirectory.file("src/main/blocklist/ut1-adult-hosts.txt")
val generateAdultBlocklist = tasks.register("generateAdultBlocklist") {
  val source = adultBlocklistSource
  val outputDir = layout.buildDirectory.dir("generated/blocklist")
  inputs.file(source).withPropertyName("adultHosts").optional()
  outputs.dir(outputDir)
  doLast {
    val target = outputDir.get().file("rocky-engine/ut1-adult-hosts.txt.gz").asFile
    if (!source.asFile.exists()) {
      logger.lifecycle("No adult-host list at ${source.asFile}; the engine ships without it.")
      return@doLast
    }
    target.parentFile.mkdirs()
    GZIPOutputStream(target.outputStream().buffered()).use { gz ->
      source.asFile.inputStream().buffered().use { it.copyTo(gz) }
    }
  }
}

sourceSets.main {
  resources.srcDir(generateAdultBlocklist)
}
