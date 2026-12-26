package me.onvo.upload.files

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.onvo.upload.GameSize
import me.onvo.upload.GameSourceKind
import me.onvo.upload.ImportProblem
import me.onvo.upload.UploadLimits

/** A game that passed every check and can be sent. Its files are copies that belong to the app. */
class ImportedGame(
    /** `index.html` first, or a script alone. */
    val files: List<GameFile>,
    val source: GameSourceKind,
    /** As the person knows it, such as "Night run.zip". Shown as text only. */
    val fileName: String,
    /** A name for the game that fits. Empty when the files say nothing. */
    val suggestedTitle: String,
    val folder: ImportFolder,
) {
    val size: GameSize = GameSize.of(files.map { it.path to it.bytes })
}

/**
 * Copies a selection into the app, one piece at a time and never through memory, and checks it.
 * What was picked can only be read for a moment, and the upload may take much longer. The files
 * run nowhere but in the isolated player.
 */
class GameReader(
    private val shelf: ImportFolder.Shelf,
    private val io: CoroutineContext = Dispatchers.IO,
) {
    /**
     * @param entry the page that the person chose after an earlier look, see [EntryPlan].
     * @throws ImportException when the files can not become a build.
     */
    suspend fun read(
        source: GameSource,
        entry: String? = null,
    ): ImportedGame = withContext(io) {
        val context = currentCoroutineContext()
        var folder: ImportFolder? = null
        try {
            val place = shelf.create().also { folder = it }
            Reading(place) { context.ensureActive() }.read(source, entry)
        } catch (error: Throwable) {
            folder?.delete()
            if (error is CancellationException) throw error
            // The place of the files may refuse in many ways: gone, no permission, no network.
            throw if (error is Exception) ImportException.of(error) else error
        }
    }

    private class Reading(
        private val folder: ImportFolder,
        private val check: () -> Unit,
    ) {
        fun read(
            source: GameSource,
            entry: String?,
        ): ImportedGame = when (source) {
            is GameSource.Single -> single(source.file, entry)
            is GameSource.Several -> website(source.files, GameSourceKind.Files, source.name, entry, isCut = false)
            is GameSource.Folder -> {
                val files = ArrayList<SourceFile>()
                var isCut = false
                for (file in source.files(entry.orEmpty().substringBeforeLast('/', ""))) {
                    check()
                    if (!FileIntake.counts(file.path)) continue
                    if (files.size == GameSource.LOOKED_AT) {
                        isCut = true
                        break
                    }
                    files += file
                }
                website(files, GameSourceKind.Folder, source.name, entry, isCut)
            }
        }

        private fun single(
            file: SourceFile,
            entry: String?,
        ): ImportedGame = when (file.path.substringAfterLast('.', "").lowercase()) {
            "zip" -> archive(file, entry)
            "html", "htm" -> page(listOf(copy(file, "index.html", UploadLimits.BYTES)), GameSourceKind.Page, file.path)
            "js", "mjs" -> {
                val script = copy(file, "game.js", UploadLimits.BYTES)
                if (script.bytes == 0L || !EntryFile(script.file).isScript) throw ImportException(ImportProblem.NotAGameScript)
                game(listOf(script), GameSourceKind.Script, file.path, title = null)
            }
            else -> throw ImportException(ImportProblem.UnsupportedFile)
        }

        private fun website(
            files: List<SourceFile>,
            kind: GameSourceKind,
            name: String,
            entry: String?,
            isCut: Boolean,
        ): ImportedGame {
            val plan = EntryPlan.of(files.map { EntryPlan.Listed(it.path, it.size ?: 0) }, entry, isCut)
            // The first count was for what the folder claims, this one is for what was really copied.
            var rest = UploadLimits.BYTES
            val copies = plan.files.map { item -> copy(files[item.index], item.path, rest).also { rest -= it.bytes } }
            return page(copies, kind, name)
        }

        private fun archive(
            file: SourceFile,
            entry: String?,
        ): ImportedGame {
            // A little more than the files, for the directory of an archive that packs nothing.
            val archive = copy(file, file.path, UploadLimits.BYTES + (4 shl 20)).file
            try {
                ZipReader(archive).use { zip ->
                    // An archive that claims too much is never unpacked.
                    val plan = EntryPlan.of(zip.entries.map { EntryPlan.Listed(it.path, it.countedSize) }, entry)
                    val files =
                        plan.files.map { item ->
                            val place = folder.place()
                            writing(place) { output -> zip.unpack(zip.entries[item.index], output, check) }
                            GameFile(item.path, place.length(), place)
                        }
                    return page(files, GameSourceKind.Archive, file.path)
                }
            } finally {
                // Unpacked it is of no use any more, and it may be as large as the game.
                archive.delete()
            }
        }

        private fun page(
            files: List<GameFile>,
            kind: GameSourceKind,
            name: String,
        ): ImportedGame {
            val entry = EntryFile(files.first().file)
            if (!entry.isPage) throw ImportException(ImportProblem.EntryIsNotHTML)
            return game(files, kind, name, entry.pageTitle)
        }

        private fun game(
            files: List<GameFile>,
            kind: GameSourceKind,
            name: String,
            title: String?,
        ) = ImportedGame(files, kind, name, GameNames.suggestion(name, title), folder)

        private fun copy(
            file: SourceFile,
            path: String,
            limit: Long,
        ): GameFile {
            check()
            if ((file.size ?: 0) > limit) throw ImportException(ImportProblem.TooLarge)
            val place = folder.place()
            var bytes = 0L
            file.open().use { input ->
                writing(place) { output ->
                    bytes = pour(input, output, limit)
                }
            }
            return GameFile(path, bytes, place)
        }

        private fun pour(
            input: InputStream,
            output: OutputStream,
            limit: Long,
        ): Long {
            val piece = ByteArray(PIECE)
            var bytes = 0L
            while (true) {
                check()
                val count = input.read(piece)
                if (count < 0) return bytes
                bytes += count
                if (bytes > limit) throw ImportException(ImportProblem.TooLarge)
                output.write(piece, 0, count)
            }
        }

        private inline fun writing(
            place: File,
            work: (OutputStream) -> Unit,
        ) = FileOutputStream(place).use(work)
    }

    private companion object {
        const val PIECE = 256 * 1024
    }
}
