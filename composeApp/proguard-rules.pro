# ONVO ProGuard rules

# Keep Kotlin metadata
-keep class kotlin.Metadata

# Keep serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class me.onvo.**$$serializer { *; }
-keepclassmembers class me.onvo.** {
    *** Companion;
}
-keepclasseswithmembers class me.onvo.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor
-keep class io.ktor.** { *; }
# Ktor 3.5's optional IntelliJ debugger detector probes these desktop-JVM types.
# Android has neither; the probe catches Throwable (including NoClassDefFoundError)
# and returns false. Suppress only those two absent optional types, not Ktor warnings.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

# Room 2.2.5 keeps database class names, but not their reflective constructors in
# R8 full mode. WorkManager loads this generated implementation with Class.newInstance().
-keep class androidx.work.impl.WorkDatabase_Impl {
    public <init>();
}
# WorkManager 2.7 also instantiates input mergers by their persisted class name.
# Its bundled class-only rule needs the same explicit no-argument constructor.
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
# Firebase discovers registrar names from manifest metadata, then invokes their
# no-argument constructor. Its bundled class-only rule has the same full-mode gap.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}

# Koin
-keep class org.koin.** { *; }

# Coil
-keep class coil3.** { *; }

# The voice of a room routes its sound itself (NoAudioHandler), so the audio switch of LiveKit is
# left out of the app. Its default handler still names those classes and is never started.
-dontwarn com.twilio.audioswitch.**
