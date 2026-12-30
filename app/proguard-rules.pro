# Keep kotlinx.serialization models & generic signatures
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.vibex.vibes.**$$serializer { *; }
-keep @kotlinx.serialization.Serializable class com.vibex.vibes.** { *; }
-keepclassmembers class com.vibex.vibes.** {
    *** Companion;
}
-keepclasseswithmembers class com.vibex.vibes.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database entities and generated implementations
-keep class com.vibex.vibes.data.db.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# Keep Media3 FFmpeg audio renderer & JNI bindings
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# OkHttp optional TLS providers
-dontwarn okhttp3.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
