plugins {
    alias(libs.plugins.onvo.kmp)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.datetime)
        }
        val desktopMain by getting {
            dependencies {
                // Only for the edits of projects that wait on the disk.
                implementation(libs.kotlinx.serialization.json)
            }
        }
    }
}
