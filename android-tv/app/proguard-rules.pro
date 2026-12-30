-keepattributes *Annotation*
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class org.tvtorrentplayer.tv.network.**$$serializer { *; }
-keepclassmembers class org.tvtorrentplayer.tv.network.** {
    *** Companion;
}
