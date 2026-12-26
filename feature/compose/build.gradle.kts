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

            // Drafts and what still has to be sent lie in files.
            implementation(libs.okio)
        }
        androidMain.dependencies {
            // Sends a post after the app was closed or came back online.
            implementation(libs.androidx.work.runtime)
        }
        commonTest.dependencies {
            implementation(libs.turbine)
        }
    }
}
