# Add project specific ProGuard rules here.
-keepclassmembers class * {
    native <methods>;
}

# Keep Oboe classes
-keep class com.google.oboe.** { *; }

# Keep MediaPipe classes
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# Keep ML Kit classes
-keep class com.google.mlkit.** { *; }
