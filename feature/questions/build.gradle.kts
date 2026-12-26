plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.cards)
            implementation(projects.shared.people)
            implementation(projects.shared.posts)
            implementation(projects.shared.tools)
        }
    }
}
