# MyTube ProGuard Rules
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.dagger.hilt.** *;
}
