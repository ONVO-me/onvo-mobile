package me.onvo.design.text

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guardrail ensuring iOS Compose Resources (`design/.../composeResources/files/onvo/strings`)
 * stay 1:1 synchronized with Android/Desktop JVM resources (`core/.../resources/onvo/strings`).
 */
class CoreDesignStringsSyncTest {
    @Test
    fun `core and design string tables have identical files and contents`() {
        val repoRoot = locateRepoRoot()
        val coreDir = File(repoRoot, "core/src/commonMain/resources/onvo/strings")
        val designDir = File(repoRoot, "design/src/commonMain/composeResources/files/onvo/strings")
        assertTrue(coreDir.isDirectory, "Missing core strings dir: ${coreDir.absolutePath}")
        assertTrue(designDir.isDirectory, "Missing design strings dir: ${designDir.absolutePath}")

        val coreFiles =
            coreDir
                .walkTopDown()
                .filter { it.isFile }
                .associateBy { it.relativeTo(coreDir).invariantSeparatorsPath }
        val designFiles =
            designDir
                .walkTopDown()
                .filter { it.isFile }
                .associateBy { it.relativeTo(designDir).invariantSeparatorsPath }

        assertEquals(
            coreFiles.keys.sorted(),
            designFiles.keys.sorted(),
            "Mismatch between core and design string resource files",
        )
        for ((relPath, coreFile) in coreFiles) {
            val designFile = designFiles.getValue(relPath)
            assertEquals(
                coreFile.readText(Charsets.UTF_8),
                designFile.readText(Charsets.UTF_8),
                "String resource drifted between core and design: $relPath",
            )
        }
    }

    private fun locateRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).canonicalFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile && File(dir, "core").isDirectory) return dir
            dir = dir.parentFile
        }
        error("Could not locate ONVO repo root from ${System.getProperty("user.dir")}")
    }
}
