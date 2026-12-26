plugins {
    alias(libs.plugins.onvo.kmp)
    alias(libs.plugins.kotlinSerialization)
}

// The native game engine: downloads, rooms, saves and the voice state machine, without any
// interface code. It is the Kotlin twin of apps/ios/Packages/OnvoPlay and passes the same vectors.
// `desktopMain` is the JVM source set. Android uses it as well.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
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
