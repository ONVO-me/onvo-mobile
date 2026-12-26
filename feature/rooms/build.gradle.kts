plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.cards)
            implementation(libs.multiplatform.settings)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.multiplatform.settings.test)
        }
    }
}
