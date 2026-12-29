# MyTube ProGuard / R8 Rules (v3.1.0 - NewPipeExtractor + android-youtube-player + Media3)

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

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

# Gson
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
-keep class com.mytube.copy.data.updater.** { *; }

# WebView JavaScript interfaces (GoogleLoginScreen + android-youtube-player)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# NewPipeExtractor + Rhino + Jsoup + NanoJson + Protobuf
-keep class org.schabi.newpipe.** { *; }
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.**
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.**
-dontwarn javax.script.**
-dontwarn org.jsoup.**
-dontwarn com.grack.nanojson.**

# PierfrancescoSoffritti android-youtube-player
-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }
-dontwarn com.pierfrancescosoffritti.androidyoutubeplayer.**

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
