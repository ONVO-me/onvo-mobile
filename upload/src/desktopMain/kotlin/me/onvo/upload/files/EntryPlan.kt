package me.onvo.upload.files

import me.onvo.upload.EntryChoice
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal
import me.onvo.upload.UploadLimits

/**
 * Decides which files of a selection are the game, before any of them is copied or unpacked.
 * Names and sizes come from strangers.
 */
class EntryPlan private constructor(
    /** The entry first. */
    val files: List<Item>,
) {
    /** One file of the selection and the path it gets in the build. */
    data class Item(
        val index: Int,
        val path: String,
        val size: Long,
    )

    data class Listed(
        val path: String,
        val size: Long,
    )

    companion object {
        private const val INDEX = "index.html"
        private const val CHOICES = 6

        /** Folders that tools write a finished game to. */
        private val finished = listOf("dist", "build", "out", "export", "public", "www", "docs")

        /**
         * @param chosen a page that the person picked, when an earlier look could not decide.
         * @param isCut the selection had more files than were listed.
         */
        fun of(
            listed: List<Listed>,
            chosen: String? = null,
            isCut: Boolean = false,
        ): EntryPlan {
            val all = listed.withIndex().filter { FileIntake.counts(it.value.path) }
            // A path that leads out is never a mistake of an export tool.
            val strange = all.map { it.value.path }.filter { path -> path.split('/').any { it == ".." || it == "." } }
            if (strange.isNotEmpty()) throw ImportException(ImportRefusal(ImportProblem.BadPath, names = strange.take(3)))

            val entry =
                chosen?.let { path ->
                    all.firstOrNull { it.value.path == path }?.value?.path ?: throw ImportException(ImportProblem.NoEntry)
                }
                    ?: all
                        .map { it.value.path }
                        .filter { it == INDEX || it.endsWith("/$INDEX") }
                        .minByOrNull { it.length }
                        ?.takeIf { page -> all.all { it.value.path.startsWith(folder(page)) } }
                    ?: throw ImportException(
                        ImportRefusal(if (isCut) ImportProblem.TooLarge else ImportProblem.NoEntry, choices(all, without = null)),
                    )

            val root = folder(entry)
            val items =
                all.filter { it.value.path.startsWith(root) }.map { (index, file) ->
                    Item(index, if (file.path == entry) INDEX else file.path.removePrefix(root), file.size)
                }
            val names = HashSet<String>()
            val bad = items.map { it.path }.filter { !FileIntake.isPath(it) || !names.add(it) }
            if (bad.isNotEmpty()) throw ImportException(ImportRefusal(ImportProblem.BadPath, names = bad.take(3)))
            if (!fits(items.map { it.size }) || (isCut && chosen == null)) {
                val bytes = items.sumOf { it.size.coerceIn(0, UploadLimits.BYTES * 4) }
                throw ImportException(
                    ImportRefusal(
                        ImportProblem.TooLarge,
                        choices(all, without = entry),
                        files = items.size,
                        // One claim of a stranger can be any number.
                        bytes = bytes.takeIf { items.none { item -> item.size !in 0..UploadLimits.BYTES * 4 } },
                    ),
                )
            }
            val (first, rest) = items.partition { it.path == INDEX }
            return EntryPlan(first + rest.sortedBy { it.path })
        }

        /** The file system decides nothing here: both numbers are checked again while copying. */
        fun fits(sizes: List<Long>): Boolean {
            if (sizes.size > UploadLimits.FILES) return false
            var total = 0L
            for (size in sizes) {
                if (size !in 0..UploadLimits.BYTES) return false
                total += size
                if (total > UploadLimits.BYTES) return false
            }
            return true
        }

        private fun choices(
            all: List<IndexedValue<Listed>>,
            without: String?,
        ): List<EntryChoice> {
            val pages =
                all.map { it.value.path }.filter { path ->
                    path != without &&
                        FileIntake.isPath(path) &&
                        path.substringAfterLast('.').lowercase().let { it == "html" || it == "htm" }
                }
            return pages
                .mapNotNull { page ->
                    val files = all.map { it.value }.filter { it.path.startsWith(folder(page)) }
                    // Beside a real index another page is only a part of the game.
                    val hasIndex = files.any { it.path == folder(page) + INDEX }
                    if (hasIndex && page != folder(page) + INDEX) return@mapNotNull null
                    if (!fits(files.map { it.size })) return@mapNotNull null
                    EntryChoice(page, files.size, files.sumOf { it.size })
                }.sortedWith(
                    compareBy(
                        { !it.path.endsWith(INDEX, ignoreCase = true) },
                        { rank(folder(it.path)) },
                        { choice -> choice.path.count { it == '/' } },
                        { it.path },
                    ),
                ).take(CHOICES)
        }

        /** Lower is more likely to hold the finished game. */
        private fun rank(folder: String): Int {
            val place = finished.indexOf(folder.trimEnd('/').substringAfterLast('/').lowercase())
            return if (place < 0) finished.size else place
        }

        private fun folder(path: String): String = path.substring(0, path.lastIndexOf('/') + 1)
    }
}
