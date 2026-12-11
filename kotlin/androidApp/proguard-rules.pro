# R8 rules for the Android release build. The libraries' own consumer rules cover Compose,
# Media3, and kotlinx.serialization; these keep the code that native libraries reach by
# reflection.

# JNA maps interfaces, callbacks, and structures by reflection; the Rust bindings use it.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * extends com.sun.jna.PointerType { *; }
-keepclassmembers class * extends com.sun.jna.Structure { public *; }
# JNA's desktop-only code refers to AWT, which Android does not have.
-dontwarn java.awt.**

# The generated Kotlin-Rust bindings and their runtime.
-keep class com.hanaretamae.kaede.core.rust.** { *; }
-keep class dev.oxikt.** { *; }
