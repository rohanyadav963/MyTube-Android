# MyTube ProGuard / R8 Rules (Phase 4 Release)

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Hilt / Dagger
-keepclassmembers class * {
    @com.google.dagger.hilt.** *;
}
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
}

# WorkManager + HiltWorker
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.mytube.copy.data.adblock.FilterListUpdateWorker { *; }

# Gson
-keepattributes SourceFile,LineNumberTable
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Domain models & Room entities
-keep class com.mytube.copy.domain.model.** { *; }
-keep class com.mytube.copy.data.local.entity.** { *; }

# WebView JavaScript interfaces
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# AndroidX Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Coil 3 & OkHttp
-dontwarn coil3.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }

# Suppress harmless compile-time annotation warnings
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
