plugins {
    alias(libs.plugins.onvo.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.people)
            implementation(projects.play)
        }
        // The files, sockets and pages of `:play` need Java, which Android and desktop both have.
        val jvmMain by creating { dependsOn(commonMain.get()) }
        androidMain {
            dependsOn(jvmMain)
            dependencies {
                implementation(libs.androidx.webkit)
                implementation(libs.androidx.core.ktx)
                implementation(libs.lifecycle.process)
                implementation(libs.koin.android)
                implementation(
                    libs.livekit.android
                        .get()
                        .toString(),
                ) {
                    // Its audio switch comes from another repository. The app routes audio by itself.
                    exclude(group = "com.github.davidliu", module = "audioswitch")
                }
            }
        }
        val desktopMain by getting { dependsOn(jvmMain) }
        val desktopTest by getting {
            dependencies {
                implementation(libs.okhttp)
                implementation(libs.okhttp.mockwebserver)
            }
        }
    }
}
