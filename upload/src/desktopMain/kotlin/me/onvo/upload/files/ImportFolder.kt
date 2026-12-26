package me.onvo.upload.files

import java.io.File
import java.util.UUID
import me.onvo.upload.ImportProblem

/** The app's own copy of one file of a game. */
data class GameFile(
    /** Relative to the folder with `index.html`. */
    val path: String,
    val bytes: Long,
    val file: File,
)

/**
 * Where the copies of one import lie. A game can have 512 MiB, so it is never in memory as a
 * whole. Names from outside never become names on this disk.
 */
class ImportFolder(
    val directory: File,
) {
    val id: String get() = directory.name

    /** An address for one more file. */
    fun place(): File = File(directory, UUID.randomUUID().toString())

    fun file(name: String): File = File(directory, name)

    fun delete() {
        directory.deleteRecursively()
    }

    /** Everything that somebody chose and that is not on the server yet. */
    class Shelf(
        private val root: File,
    ) {
        fun create(): ImportFolder {
            val folder = File(root, UUID.randomUUID().toString())
            if (!folder.mkdirs()) {
                throw ImportException(if (root.usableSpace < 1024 * 1024) ImportProblem.Space else ImportProblem.Access)
            }
            return ImportFolder(folder)
        }

        fun folders(): List<ImportFolder> = root
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .map(::ImportFolder)

        /** Removes what earlier launches left behind. */
        fun clean(keep: Set<String>) {
            root
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory && it.name !in keep }
                .forEach { it.deleteRecursively() }
        }
    }
}
