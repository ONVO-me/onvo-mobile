plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.upload)
            implementation(projects.shared.cards)
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
        }
    }
}
