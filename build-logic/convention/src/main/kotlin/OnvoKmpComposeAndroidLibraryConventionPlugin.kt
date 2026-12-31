import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

/**
 * KMP + Compose Multiplatform + Android library.
 *
 * Use for UI modules with Compose composables that need to render on Android: `:ui`.
 */
class OnvoKmpComposeAndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("onvo.kmp.android.library")
                apply("org.jetbrains.compose")
                apply("org.jetbrains.kotlin.plugin.compose")
            }

            // Feed the repo-root stability config to the Compose compiler so cross-module
            // immutable types (:domain, :presentation State, kotlinx.collections.immutable) are
            // treated as stable and skippable. Previously this file existed but was never wired,
            // so the compiler fell back to "unstable across module boundary" and over-recomposed.
            val isReleaseOnlyBuild =
                gradle.startParameter.taskNames.any {
                    it.contains("Release", ignoreCase = true) || it.contains("Performance", ignoreCase = true)
                } &&
                    gradle.startParameter.taskNames.none {
                        it.contains("Debug", ignoreCase = true) || it.contains("Test", ignoreCase = true)
                    }

            extensions.configure<ComposeCompilerGradlePluginExtension> {
                stabilityConfigurationFiles.add(
                    rootProject.layout.projectDirectory.file("compose_compiler_config.conf"),
                )
                if (isReleaseOnlyBuild) {
                    includeSourceInformation.set(false)
                    includeTraceMarkers.set(false)
                }
            }

            // Compose dependencies are added in the module's build.gradle.kts via
            // ComposePlugin.dependencies(project). Convention plugin only wires the plugin chain.
        }
    }
}
