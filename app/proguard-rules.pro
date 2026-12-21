# Production R8 / ProGuard rules for LOADERS

# Keep line numbers for crash diagnostics while hiding original file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Strip debug/verbose/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Kotlinx Serialization
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-dontwarn androidx.room.paging.**

# youtubedl-android / FFmpeg / Aria2c native & reflection wrappers
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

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
-keep class com.example.ui.navigation.LoadersRoute** { *; }
-keep class com.example.domain.model.** { *; }

# ---------------------------------------------------------------------------
# Release-build safety net: names and members R8 must not rewrite
# ---------------------------------------------------------------------------

# Room persists enums through LoadersTypeConverters (name on write, valueOf on
# read), so the enum members themselves have to survive R8.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# kotlinx.serialization DTOs on the runtime component update path. The broad
# com.example.** rules above already cover these; pinning them here keeps the
# update metadata parsing intact if those patterns are ever narrowed.
-keep class com.example.updates.OfficialComponentUpdateManager$PartialDownloadMeta { *; }
-keep class com.example.updates.OfficialComponentUpdateManager$PartialDownloadMeta$$serializer { *; }
-keep class com.example.updates.OfficialComponentUpdateManager$GitHubReleaseDto { *; }
-keep class com.example.updates.OfficialComponentUpdateManager$GitHubReleaseDto$$serializer { *; }
-keep class com.example.updates.OfficialComponentUpdateManager$GitHubAssetDto { *; }
-keep class com.example.updates.OfficialComponentUpdateManager$GitHubAssetDto$$serializer { *; }

# OkHttp picks its TLS platform implementation reflectively by class name.
-keepnames class okhttp3.internal.platform.** { *; }
-keepnames class okhttp3.internal.platform.android.** { *; }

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
