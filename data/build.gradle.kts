plugins {
    alias(libs.plugins.onvo.kmp.android.library)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            implementation(projects.domain)
            implementation(projects.platform)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)

            // Ktor
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.serialization.json)
            implementation(libs.ktor.client.mock)

            // Settings
            implementation(libs.multiplatform.settings)

            implementation(libs.kermit)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.multiplatform.settings.test)
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.ktor.client.cio)
            }
        }
    }
}

// Base-URL override (Step-0 contract): Gradle property -> BuildConfig -> :data. This is the
// SINGLE authoritative base-URL channel (consumed by platformBaseUrlProvider()/AndroidBaseUrl.kt).
// Pass at build/run time to target a local backend, e.g. `-Ponvo.apiBaseUrl=http://10.0.2.2:1010/`
// (emulator) or `-Ponvo.apiBaseUrl=http://192.168.1.50:1010/` (real device).
// D7: blank (no override) resolves to PRODUCTION (api.onvo.me) via resolveBackendConfig — NOT the
// emulator. (Corrects a stale comment that claimed blank fell back to 10.0.2.2.)
android {
    buildFeatures { buildConfig = true }
    defaultConfig {
        fun prop(name: String): String = (project.findProperty(name) as String?)?.trim().orEmpty()
        buildConfigField("String", "ONVO_API_BASE_URL", "\"${prop("onvo.apiBaseUrl")}\"")
        buildConfigField("String", "ONVO_UPLOAD_BASE_URL", "\"${prop("onvo.uploadBaseUrl")}\"")
        // Without a key the app has no GIFs. Nothing else depends on it.
        buildConfigField("String", "ONVO_GIPHY_KEY", "\"${prop("onvo.giphyKey")}\"")
        buildConfigField("String", "ONVO_CDN_BASE_URL", "\"${prop("onvo.cdnBaseUrl")}\"")
        buildConfigField("String", "ONVO_WEB_BASE_URL", "\"${prop("onvo.webBaseUrl")}\"")
    }
}

// Live integration tests (toggle-gated) read JVM system properties — but a forked Gradle test JVM
// does NOT inherit `-P` Gradle properties automatically. Forward the live-test toggle + base-URL
// overrides so `./gradlew :data:desktopTest -Ponvo.liveTests=true -Ponvo.apiBaseUrl=...` actually
// reaches `System.getProperty(...)` inside the tests. Env vars (ONVO_LIVE_TESTS / ONVO_API_BASE_URL)
// are inherited by the forked JVM already, so this only wires the Gradle-property path.
tasks.withType<Test>().configureEach {
    fun forward(prop: String) {
        (project.findProperty(prop) as String?)?.takeIf { it.isNotBlank() }?.let { systemProperty(prop, it) }
    }
    forward("onvo.liveTests")
    forward("onvo.apiBaseUrl")
    forward("onvo.uploadBaseUrl")
    forward("onvo.cdnBaseUrl")
    forward("onvo.webBaseUrl")
}

// NOTE: Room was wired (plugin + KSP + runtime) but had ZERO @Entity/@Dao/@Database and no
// schemas — dead build weight. Removed (offline persistence isn't needed for parity; RN ships
// no local DB). Re-add behind a real DAO/Database if an offline cache is introduced later.
