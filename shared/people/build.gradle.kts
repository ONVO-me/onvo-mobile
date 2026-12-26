plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // The box for questions attaches what the composers do.
            implementation(projects.shared.tools)
        }
    }
}
