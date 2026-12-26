plugins {
    alias(libs.plugins.onvo.kmp)
}

// The base of every view model: one state, intents in, one-time effects out.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.lifecycle.viewmodel)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
