# Preserve generic signatures, inner classes, and annotations required by JNA & UniFFI under R8 full mode
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep JNA JNI reflection targets & UniFFI FFI structs/interfaces intact
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public *;
    protected *;
}
-keep class uniffi.** { *; }
-keep class com.chose.unheard.core.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Keep Media3 PlaybackService, DataSource, WebView JS Bridge, and session entrypoints intact
-keep class androidx.media3.** { *; }
-keep class com.chose.unheard.playback.** { *; }
-keepclassmembers class * implements androidx.media3.common.Player { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
