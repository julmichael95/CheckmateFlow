# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ─── kotlinx.serialization ────────────────────────────────────────────────────
# The serialization plugin generates companion objects and descriptors that R8
# would otherwise strip or rename.  These rules mirror the official guidance at
# https://github.com/Kotlin/kotlinx.serialization#android

# Keep the @Serializable annotation itself and its companions
-keepattributes *Annotation*, InnerClasses

# Keep generated serializer companions for every @Serializable class
-keepclassmembers class **$$serializer {
    static **$$serializer INSTANCE;
}
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
    static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep serializer factories that are looked up reflectively at runtime
-keep,includedescriptorclasses class com.example.checkmateflow.**$$serializer { *; }

# Preserve the SerializersModule / format implementations
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
