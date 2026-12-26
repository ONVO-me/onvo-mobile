import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * KMP module + Android target via standard `com.android.library` (AGP-agnostic).
 * Avoids the AGP-9-experimental `com.android.kotlin.multiplatform.library`
 * which had unresolved DSL on first build try (see ARCHITECTURE.md §7).
 *
 * Adds Android target on top of the base KMP setup.
 *
 * Use for modules that need Android-specific code: `:data`, `:platform`.
 */
class OnvoKmpAndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("onvo.kmp")
                apply("com.android.library")
            }

            extensions.configure<KotlinMultiplatformExtension> {
                androidTarget {
                    compilations.all {
                        compileTaskProvider.configure {
                            compilerOptions {
                                jvmTarget.set(JvmTarget.JVM_17)
                            }
                        }
                    }
                }
            }

            extensions.configure<LibraryExtension> {
                namespace = "me.onvo" + project.path.replace(":", ".").replace("-", ".")
                compileSdk = libs.findVersion("android-compileSdk").get().requiredVersion.toInt()
                defaultConfig {
                    minSdk = libs.findVersion("android-minSdk").get().requiredVersion.toInt()
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
        }
    }
}
