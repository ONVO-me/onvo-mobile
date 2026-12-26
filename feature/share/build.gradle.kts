plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.cards)
            implementation(projects.shared.people)
            implementation(libs.qrose)
        }
    }
}
