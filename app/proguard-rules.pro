# Production R8 / ProGuard rules for LOADERS

# No name changes, ever. Ziad's condition for turning R8 on: class, method and field names
# stay exactly as written, so a stack trace, a reflection lookup or a serialized field name
# means the same thing in a shrunk build as in the source. Shrinking and optimisation stay on.
-dontobfuscate

# Keep line numbers and class/method names for readable diagnostics stack traces without blocking shrinking
-keepnames class com.loadz.**
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault

# Strip debug/verbose/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Kotlinx Serialization (R8 full mode safe)
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep @kotlinx.serialization.Serializable class com.loadz.** { *; }
-keep,includedescriptorclasses class com.loadz.**$$serializer { *; }
-keepclassmembers class com.loadz.** {
    *** Companion;
}
-keepclasseswithmembers class com.loadz.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.loadz.updates.OfficialComponentUpdateManager$GitHubReleaseDto { *; }
-keep class com.loadz.updates.OfficialComponentUpdateManager$GitHubAssetDto { *; }
-keep class com.loadz.updates.OfficialComponentUpdateManager$PartialDownloadMeta { *; }

# WorkManager workers instantiated via reflection
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Room Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-dontwarn androidx.room.paging.**

# youtubedl-android / FFmpeg / Aria2c / Jackson native & reflection wrappers
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**
-dontwarn com.fasterxml.jackson.**

# OkHttp / Okio / Conscrypt
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# AndroidX WebKit
-keep class androidx.webkit.** { *; }
-dontwarn androidx.webkit.**

# JNI native methods required by bundled binaries (youtubedl-android / FFmpeg / Python)
-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}

# App Links & Core models kept for serialization/reflection safety
-keep class com.loadz.ui.navigation.LoadersRoute** { *; }
-keep class com.loadz.domain.model.** { *; }

# Jackson is loaded by youtubedl-android's YoutubeDL object initializer
# (ObjectMapper in the static initializer), not by our code. The AAR ships no
# consumer rules, so R8 renames and strips it and engine init dies on a
# class-load error before yt-dlp ever runs.
-keep class com.fasterxml.jackson.databind.** { *; }
-keep class com.fasterxml.jackson.core.** { *; }
-keep class com.fasterxml.jackson.annotation.** { *; }
-keepnames class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
# Jackson finds its modules through ServiceLoader; the implementing classes must
# keep their names and no-arg constructors.
-keep class * implements com.fasterxml.jackson.databind.Module { *; }
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* <fields>;
}
