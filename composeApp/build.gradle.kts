import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinComposeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.onvo.detekt)
    alias(libs.plugins.onvo.android.application)
    // Firebase + Crashlytics applied conditionally (need google-services.json present)
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
}

/** Allow CI to override the AdMob app ID. */
fun secretOrDefault(
    propertyName: String,
    default: String,
): String = (project.findProperty(propertyName) as? String)
    ?: System.getenv(propertyName)
    ?: default

kotlin {
    androidTarget {
        // Match the Java compile target (17, set by the android.application convention) — the
        // KMP androidTarget otherwise defaults Kotlin to 21, failing JVM-target consistency.
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    jvm("desktop")
    // Always configure Apple arm64 targets (device + simulator for DarwinKit x86sim).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            export(projects.domain)
            export(projects.platform)
            // Apple system frameworks needed by :platform/:design/:feature:player iosMain bridges
            // and iosApp Swift hosts. AppTrackingTransparency is intentionally omitted (no IDFA).
            listOf(
                "AuthenticationServices",
                "StoreKit",
                "SafariServices",
                "LocalAuthentication",
                "Photos",
                "PhotosUI",
                "AVFoundation",
                "AVKit",
                "ImageIO",
                "UserNotifications",
                "WebKit",
                "Network",
            ).forEach { framework ->
                linkerOpts.add("-framework")
                linkerOpts.add(framework)
            }
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            api(projects.domain)
            implementation(projects.data)
            api(projects.platform)
            implementation(projects.design)
            implementation(projects.navigation)
            implementation(projects.mvi)
            implementation(projects.play)
            implementation(projects.shared.cards)
            implementation(projects.shared.people)
            implementation(projects.shared.posts)
            implementation(projects.shared.tools)
            implementation(projects.feature.agents)
            implementation(projects.feature.auth)
            implementation(projects.feature.chat)
            implementation(projects.feature.compose)
            implementation(projects.feature.extras)
            implementation(projects.feature.games)
            implementation(projects.feature.home)
            implementation(projects.feature.inbox)
            implementation(projects.feature.membership)
            implementation(projects.feature.notifications)
            implementation(projects.feature.people)
            implementation(projects.feature.player)
            implementation(projects.feature.profile)
            implementation(projects.feature.projects)
            implementation(projects.feature.questions)
            implementation(projects.feature.rooms)
            implementation(projects.feature.search)
            implementation(projects.feature.settings)
            implementation(projects.feature.share)
            implementation(projects.feature.stories)
            implementation(projects.feature.studio)
            implementation(projects.feature.thread)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)

            // Needed at the DI assembly point even though :data/:platform expose interfaces
            implementation(libs.ktor.client.core)
            implementation(libs.multiplatform.settings)
            implementation(libs.multiplatform.settings.no.arg)

            implementation(libs.lifecycle.viewmodel)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.viewmodel.savedstate)
            implementation(libs.lifecycle.runtime.compose)

            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)

            implementation(libs.navigation3.ui)
            implementation(libs.navigation3.runtime)
            implementation(libs.lifecycle.viewmodel.navigation3)

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)

            implementation(libs.kermit)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.koin.test)
            implementation(libs.multiplatform.settings.test)
            implementation(libs.turbine)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.profileinstaller)
            implementation(libs.koin.android)
            implementation(libs.kotlinx.coroutines.android)

            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.messaging)
            implementation(libs.firebase.crashlytics)
            implementation(libs.play.services.ads)
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
        val desktopTest by getting {
            dependencies {
                // Compose UI screenshot harness (runDesktopComposeUiTest + captureToImage).
                implementation(compose.desktop.uiTestJUnit4)
                implementation(projects.testkit)
            }
        }
    }
}

android {
    sourceSets["main"].manifest.srcFile("src/androidMain/AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/androidMain/res")
    sourceSets["main"].resources.srcDirs("src/androidMain/resources")
    sourceSets["main"].baselineProfiles.srcDir("src/androidMain/baselineProfiles")
    // The nondebuggable local performance build needs the same narrow loopback HTTP
    // exceptions as debug. Release continues to use only the HTTPS-only main policy.
    sourceSets["performance"].res.srcDir("src/debug/res")

    buildFeatures.buildConfig = true
    buildFeatures.resValues = true

    defaultConfig {
        buildConfigField("boolean", "PLAY_ACTIVITY", (findProperty("onvo.playActivity") == "true").toString())
        // D7: base URLs are NOT defined here. The runtime DI binds `platformBaseUrlProvider()`,
        // whose Android actual reads `:data`'s BuildConfig (`ONVO_API_BASE_URL` etc., see
        // data/build.gradle.kts + AndroidBaseUrl.kt) — that is the single authoritative channel.
        // The former API_BASE_URL/API_UPLOAD_URL/API_CDN_URL fields here were never consumed and
        // were removed to eliminate the conflicting second channel / wrong-env risk.
        // AdMob test ad unit IDs (DECISIONS.md B.2)
        buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/6300978111\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/1033173712\"")
        buildConfigField("String", "ADMOB_REWARDED_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/5224354917\"")
        buildConfigField("String", "ADMOB_REWARDED_INTERSTITIAL_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/5354025314\"")
        buildConfigField("String", "ADMOB_APP_OPEN_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/3419835294\"")
        // M28: AdMob app id fed into the manifest via a placeholder (see AndroidManifest
        // `${admobAppId}`), overridable via -PADMOB_APP_ID / env; published id is the fallback.
        manifestPlaceholders["admobAppId"] =
            secretOrDefault("ADMOB_APP_ID", "ca-app-pub-3956597582282207~3934308288")

        // Push works with google-services.json, or with these four properties, for example in
        // ~/.gradle/gradle.properties. Without either the app says that push is not configured.
        if (!file("src/androidMain/google-services.json").exists()) {
            val firebase =
                mapOf(
                    "google_app_id" to "onvo.firebase.appId",
                    "google_api_key" to "onvo.firebase.apiKey",
                    "project_id" to "onvo.firebase.projectId",
                    "gcm_defaultSenderId" to "onvo.firebase.senderId",
                ).mapValues { (_, property) -> secretOrDefault(property, "") }
            if (firebase.values.all(String::isNotEmpty)) {
                firebase.forEach { (name, value) -> resValue("string", name, value) }
            }
            // Crashlytics looks for an ID that only its plugin adds, and stops the app without it.
            resValue("bool", "com.crashlytics.RequireBuildId", "false")
        }
    }
}

compose.desktop {
    application {
        mainClass = "me.onvo.composeApp.desktop.MainKt"
        // Compose Desktop's checkRuntime needs jpackage, which the Android Studio JBR omits.
        // Pin to a system JDK 21 (override via gradle.properties if you have a different path).
        javaHome = (project.findProperty("org.gradle.java.home") as? String)
            ?: System.getenv("JAVA_HOME")
            ?: "C:\\Program Files\\Java\\jdk-21"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "ONVO"
            packageVersion = (project.findProperty("onvo.versionName") as? String) ?: "0.1.0"
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "me.onvo.composeApp.resources"
    generateResClass = auto
}

// Which types of other modules count as stable.
val isReleaseOnlyComposeBuild =
    gradle.startParameter.taskNames.any {
        it.contains("Release", ignoreCase = true) || it.contains("Performance", ignoreCase = true)
    } &&
        gradle.startParameter.taskNames.none {
            it.contains("Debug", ignoreCase = true) || it.contains("Test", ignoreCase = true)
        }

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_compiler_config.conf"),
    )
    if (isReleaseOnlyComposeBuild) {
        includeSourceInformation.set(false)
        includeTraceMarkers.set(false)
    }
}

// Conditionally apply Google Services + Crashlytics plugins only if config files exist
afterEvaluate {
    val googleServicesFile = file("src/androidMain/google-services.json")
    if (googleServicesFile.exists()) {
        pluginManager.apply("com.google.gms.google-services")
        pluginManager.apply("com.google.firebase.crashlytics")
    } else {
        logger.warn("[composeApp] google-services.json not found — Firebase plugins not applied")
    }
}
