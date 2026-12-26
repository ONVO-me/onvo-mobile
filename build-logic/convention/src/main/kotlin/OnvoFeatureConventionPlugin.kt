import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.compose.ComposePlugin
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * A module with screens (`:feature:*`) or with interface parts that several features share
 * (`:shared:*`). It brings the layers a feature may use, the design system, navigation,
 * Koin and the test kit, so that a feature's own build file only names what is special.
 *
 * `:data` is left out on purpose. A feature talks to the interfaces in `:domain`.
 */
class OnvoFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("onvo.kmp.compose.android.library")
                apply("org.jetbrains.kotlin.plugin.serialization")
            }
            val compose = ComposePlugin.Dependencies(this)
            fun lib(name: String) = libs.findLibrary(name).get()

            extensions.configure<KotlinMultiplatformExtension> {
                sourceSets.apply {
                    commonMain.dependencies {
                        implementation(project(":core"))
                        implementation(project(":domain"))
                        implementation(project(":platform"))
                        implementation(project(":design"))
                        implementation(project(":navigation"))
                        implementation(project(":mvi"))

                        implementation(lib("kotlinx-coroutines-core"))
                        implementation(lib("kotlinx-collections-immutable"))
                        implementation(lib("kotlinx-datetime"))
                        implementation(lib("kotlinx-serialization-json"))
                        implementation(lib("lifecycle-viewmodel"))
                        implementation(lib("lifecycle-viewmodel-compose"))
                        implementation(lib("lifecycle-viewmodel-savedstate"))
                        implementation(lib("lifecycle-runtime-compose"))
                        implementation(lib("navigation3-runtime"))
                        implementation(project.dependencies.platform(lib("koin-bom")))
                        implementation(lib("koin-core"))
                        implementation(lib("koin-compose"))
                        implementation(lib("koin-compose-viewmodel"))
                        implementation(lib("coil-compose"))
                        implementation(lib("kermit"))
                    }
                    androidMain.dependencies {
                        implementation(lib("androidx-activity-compose"))
                        implementation(lib("kotlinx-coroutines-android"))
                    }
                    if (project.path != ":testkit") {
                        getByName("desktopTest").dependencies {
                            implementation(project(":testkit"))
                            implementation(compose.desktop.currentOs)
                            implementation(compose.desktop.uiTestJUnit4)
                        }
                    }
                }
            }
        }
    }
}
