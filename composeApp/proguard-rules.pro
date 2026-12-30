# ONVO ProGuard rules

# Keep Kotlin metadata
-keep class kotlin.Metadata

# Keep serialization & generic type metadata for R8 full mode
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class me.onvo.**$$serializer { *; }
-keepclassmembers class me.onvo.** {
    *** Companion;
}
-keepclasseswithmembers class me.onvo.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor (surgical rules instead of blanket io.ktor.** keep so R8 shrinks & inlines unused code)
-keep class * implements io.ktor.client.HttpClientEngineContainer {
    public <init>();
}
-keep class io.ktor.client.engine.okhttp.** { *; }
-keep class io.ktor.serialization.kotlinx.json.** { *; }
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

# Koin (DSL uses direct Kotlin lambdas; keep only qualifier/ViewModel/component entry points)
-keep class org.koin.core.component.KoinComponent
-keep class org.koin.core.qualifier.** { *; }
-keep class org.koin.androidx.viewmodel.** { *; }

# Coil 3 (preserve ServiceLoader fetchers/decoders + OkHttp/GIF/SVG components while allowing R8 shrinking)
-keep class * implements coil3.util.FetcherServiceLoaderTarget {
    public <init>();
}
-keep class * implements coil3.util.DecoderServiceLoaderTarget {
    public <init>();
}
-keep class coil3.network.okhttp.** { *; }
-keep class coil3.gif.** { *; }
-keep class coil3.svg.** { *; }

# Preserve @JavascriptInterface methods invoked by Android WebView JS (NoticeBridge, GameBridge)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# The voice of a room routes its sound itself (NoAudioHandler), so the audio switch of LiveKit is
# left out of the app. Its default handler still names those classes and is never started.
-dontwarn com.twilio.audioswitch.**
