package me.onvo.upload.files

import java.io.File
import java.io.InputStream
import me.onvo.upload.UploadLimits

/** One file of a selection, wherever it lies. */
class SourceFile(
    /** Relative to the selection, with `/`. */
    val path: String,
    /** Null when the place does not tell. */
    val size: Long?,
    val open: () -> InputStream,
)

/** What somebody chose in the system picker or handed over from another app. */
sealed interface GameSource {
    /** As the person knows it, such as "Night run.zip". Shown as text only. */
    val name: String

    class Single(
        val file: SourceFile,
    ) : GameSource {
        override val name: String get() = file.path
    }

    /** Several files that were marked together. They count as one folder. */
    class Several(
        override val name: String,
        val files: List<SourceFile>,
    ) : GameSource

    interface Folder : GameSource {
        /**
         * The files below [path], the ones near the top first. Folders whose name says that they
         * are hidden can be left out. The reader stops asking when there are too many.
         */
        fun files(path: String = ""): Sequence<SourceFile>
    }

    companion object {
        /** More files than this are not looked at. A folder of code easily has many thousands. */
        const val LOOKED_AT = 8 * UploadLimits.FILES
    }
}

/** A folder on a disk that Java can read. */
class DiskFolder(
    private val root: File,
) : GameSource.Folder {
    override val name: String get() = root.name

    override fun files(path: String): Sequence<SourceFile> = sequence {
        val waiting = ArrayDeque(listOf(path.trim('/')))
        while (waiting.isNotEmpty()) {
            val folder = waiting.removeFirst()
            val children = File(root, folder).listFiles().orEmpty().sortedBy { it.name }
            for (child in children) {
                // A link could lead out of the folder.
                if (java.nio.file.Files
                        .isSymbolicLink(child.toPath())
                ) {
                    continue
                }
                val inside = if (folder.isEmpty()) child.name else "$folder/${child.name}"
                if (child.isDirectory) {
                    if (!FileIntake.isHidden(child.name)) waiting += inside
                } else if (child.isFile) {
                    yield(SourceFile(inside, child.length()) { child.inputStream() })
                }
            }
        }
    }
}
