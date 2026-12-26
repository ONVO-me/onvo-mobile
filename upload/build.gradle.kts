plugins {
    alias(libs.plugins.onvo.kmp)
    alias(libs.plugins.kotlinSerialization)
}

// Brings the files of a game from the phone to a private build: reading folders and archives of
// strangers, checking them, and sending them so that nothing is lost when the app ends in between.
// `desktopMain` is the JVM source set. Android uses it as well.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            implementation(projects.domain)
            implementation(projects.play)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.collections.immutable)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.okhttp)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.okhttp.mockwebserver)
            }
        }
    }
}
