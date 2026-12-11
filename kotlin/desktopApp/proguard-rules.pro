# ProGuard rules for the desktop release package. The Compose Gradle plugin adds the rules for
# Compose, Skiko, and Kotlin; these keep the code that native libraries reach by reflection.

# JNA maps interfaces, callbacks, and structures by reflection: the Rust bindings, the
# desktop's X11, Windows, and portal bindings, and the video player all use it.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * extends com.sun.jna.PointerType { *; }
-keepclassmembers class * extends com.sun.jna.Structure { public *; }

# The generated Kotlin-Rust bindings and their runtime.
-keep class com.hanaretamae.kaede.core.rust.** { *; }
-keep class dev.oxikt.** { *; }

# The video player loads its platform backends by name.
-keep class io.github.kdroidfilter.** { *; }

# The JetBrains Runtime API is looked up reflectively and is optional on other runtimes.
-keep class com.jetbrains.** { *; }
-dontwarn com.jetbrains.**

# kotlinx.serialization looks up generated serializers by name.
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * { kotlinx.serialization.KSerializer serializer(...); }
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
    *** Companion;
}
