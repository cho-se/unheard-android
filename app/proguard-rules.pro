# Keep JNA & UniFFI FFI structs/interfaces intact under R8 minification
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.** { *; }
-keep class com.chose.unheard.core.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Keep Media3 PlaybackService entrypoints & session callbacks intact
-keep class com.chose.unheard.playback.UnheardPlaybackService { *; }
-keepclassmembers class * implements androidx.media3.common.Player { *; }
