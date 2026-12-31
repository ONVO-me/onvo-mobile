import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * For `:composeApp` — the Android application entry point. Note: this is intentionally
 * a separate plugin from `onvo.kmp.android.library` because `:composeApp` uses
 * `com.android.application` (app), not the library plugin.
 */
class OnvoAndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("com.android.application")
                apply("onvo.detekt")
            }

            // Read version from gradle.properties (single source of truth — DECISIONS.md A.8)
            val rootProps =
                Properties().apply {
                    load(rootProject.file("gradle.properties").inputStream())
                }
            val onvoVersionName = rootProps.getProperty("onvo.versionName") ?: "0.0.0"
            val onvoVersionCode = rootProps.getProperty("onvo.versionCode")?.toInt() ?: 1

            extensions.configure<ApplicationExtension> {
                namespace = "me.onvo.onvo"
                compileSdk =
                    libs
                        .findVersion("android-compileSdk")
                        .get()
                        .requiredVersion
                        .toInt()

                defaultConfig {
                    applicationId = "me.onvo.onvo"
                    minSdk =
                        libs
                            .findVersion("android-minSdk")
                            .get()
                            .requiredVersion
                            .toInt()
                    targetSdk =
                        libs
                            .findVersion("android-targetSdk")
                            .get()
                            .requiredVersion
                            .toInt()
                    versionCode = onvoVersionCode
                    versionName = onvoVersionName
                    buildConfigField("boolean", "LOCAL_DEVELOPMENT", "false")
                }

                androidResources {
                    // Keep only ONVO's 30 supported locales in resources.arsc instead of 80+ Play/AndroidX locales.
                    localeFilters +=
                        listOf(
                            "en",
                            "ar",
                            "bn",
                            "cs",
                            "de",
                            "el",
                            "es",
                            "fa",
                            "fil",
                            "fr",
                            "hi",
                            "hu",
                            "id",
                            "it",
                            "ja",
                            "ko",
                            "ms",
                            "nl",
                            "pl",
                            "pt-rBR",
                            "ro",
                            "ru",
                            "sv",
                            "th",
                            "tr",
                            "uk",
                            "ur",
                            "vi",
                            "b+zh+Hans",
                            "b+zh+Hant",
                            "zh-rCN",
                            "zh-rTW",
                        )
                    // Android reads JVM classpath `/onvo/strings/`; the Compose Resources asset mirror
                    // (`assets/composeResources/.../files/onvo/strings`) is only needed on iOS.
                    // Excluding `strings` directories from AAPT2 assets saves ~2.03 MB compressed
                    // (~7.14 MB raw) while keeping iOS bundles and `CoreDesignStringsSyncTest` untouched.
                    ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~:!<dir>strings"
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }

                buildTypes {
                    getByName("debug") {
                        applicationIdSuffix = ".kmp.dev"
                        versionNameSuffix = "-dev"
                        resValue("string", "app_name", "ONVO Kotlin Dev")
                        buildConfigField("boolean", "LOCAL_DEVELOPMENT", "true")
                        resValue("string", "application_id", "me.onvo.onvo.kmp.dev")
                    }
                    getByName("release") {
                        isMinifyEnabled = true
                        isShrinkResources = true
                        ndk {
                            debugSymbolLevel = "SYMBOL_TABLE"
                        }
                        // Shortcuts name the package in a file, where no placeholder works.
                        resValue("string", "application_id", "me.onvo.onvo")
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro",
                        )
                    }
                    create("performance") {
                        // Update the existing local app with production-style optimization;
                        // never share the Play package or its signing configuration.
                        initWith(getByName("release"))
                        applicationIdSuffix = ".kmp.dev"
                        versionNameSuffix = "-dev-performance"
                        signingConfig = signingConfigs.getByName("debug")
                        isDebuggable = false
                        isMinifyEnabled = true
                        isShrinkResources = true
                        matchingFallbacks += "release"
                        resValue("string", "app_name", "ONVO Kotlin Dev")
                        buildConfigField("boolean", "LOCAL_DEVELOPMENT", "true")
                        resValue("string", "application_id", "me.onvo.onvo.kmp.dev")
                    }
                }

                // Produce targeted arm64-v8a / armeabi-v7a / x86_64 APKs alongside a universal
                // APK for direct sideloading and emulator E2E while keeping AAB bundle tasks untouched.
                val isBundleTask = gradle.startParameter.taskNames.any { it.contains("bundle", ignoreCase = true) }
                if (!isBundleTask) {
                    splits {
                        abi {
                            isEnable = true
                            reset()
                            include("arm64-v8a", "armeabi-v7a", "x86_64")
                            isUniversalApk = true
                        }
                    }
                }

                packaging {
                    resources.excludes.add("META-INF/{AL2.0,LGPL2.1}")
                    resources.excludes.add("META-INF/versions/9/previous-compilation-data.bin")
                    resources.excludes.add("DebugProbesKt.bin")
                    resources.excludes.add("META-INF/INDEX.LIST")
                    resources.excludes.add("kotlin-tooling-metadata.json")
                    resources.excludes.add("**/*.proto")
                    // Strip legacy/unused JNA and emulator-only 32-bit x86 native libraries.
                    jniLibs.excludes.addAll(listOf("**/mips/**", "**/mips64/**", "**/armeabi/**", "**/x86/**"))
                }
            }
        }
    }
}
