import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinTargetWithTests

/**
 * Base KMP plugin: applies kotlin-multiplatform, configures common targets
 * (jvm/desktop, iosArm64, iosSimulatorArm64), JVM toolchain, and
 * common test deps. Use for pure-Kotlin modules with no Android sources
 * (`:core`, `:domain`, `:presentation`).
 */
class OnvoKotlinMultiplatformConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("org.jetbrains.kotlin.multiplatform")
                apply("onvo.detekt")
            }

            extensions.configure<KotlinMultiplatformExtension> {
                applyDefaultHierarchyTemplate()

                jvm("desktop") {
                    @Suppress("OPT_IN_USAGE")
                    (this as KotlinTargetWithTests<*, *>)
                    compilations.all {
                        compileTaskProvider.configure {
                            compilerOptions {
                                jvmTarget.set(JvmTarget.JVM_17)
                            }
                        }
                    }
                }

                iosArm64()
                iosSimulatorArm64()
                // Only arm64 device + simulator targets are supported; iosX64 and armv7 are
                // dropped (Apple Silicon simulators and darwinkit x86sim run iosSimulatorArm64).

                sourceSets.apply {
                    commonMain.dependencies {
                        // Modules add their own deps; we only set the version-catalog defaults
                    }
                    commonTest.dependencies {
                        implementation(libs.findLibrary("kotlin-test").get())
                        implementation(libs.findLibrary("kotlinx-coroutines-test").get())
                        implementation(libs.findLibrary("turbine").get())
                    }
                }

                compilerOptions {
                    freeCompilerArgs.add("-Xexpect-actual-classes")
                }
            }

            // Pictures in tests join Gellix and SF Arabic the way Android does.
            tasks.withType<Test>().configureEach {
                environment("FONTCONFIG_FILE", rootProject.file("testkit/fonts/fonts.conf").path)
                // Headless Linux CI has no GPU/GLX; software Skiko avoids native SIGSEGV 139.
                systemProperty("skiko.renderApi", System.getProperty("skiko.renderApi") ?: "SOFTWARE_FAST")
                testLogging {
                    events("failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                }
            }

            java {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
    }
}

private fun Project.java(action: org.gradle.api.plugins.JavaPluginExtension.() -> Unit) {
    extensions.configure(action)
}
