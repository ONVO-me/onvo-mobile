plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.posts)
            implementation(projects.shared.people)
            implementation(projects.shared.cards)
        }
    }
}
