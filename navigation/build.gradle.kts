plugins {
    alias(libs.plugins.onvo.kmp.compose.android.library)
    alias(libs.plugins.kotlinSerialization)
}

// What can be opened, and how a feature offers its screens. No screens in here.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(compose.runtime)
            api(compose.ui)
            api(compose.animation)
            api(libs.navigation3.runtime)
            api(project.dependencies.platform(libs.koin.bom))
            api(libs.koin.core)
            implementation(projects.core)
            implementation(projects.domain)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
