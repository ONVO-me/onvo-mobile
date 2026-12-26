package me.onvo.upload

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameManifest
import me.onvo.play.bundles.PackedGame
import me.onvo.upload.files.GameFile
import me.onvo.upload.files.ImportFolder

/**
 * What an upload has to remember to go on after the end of the app. It lies next to the files of
 * the game, in the private storage of the app and outside of backups, because it holds the key of
 * the archive.
 */
@Serializable
internal data class UploadRecord(
    /** The account that began it. */
    val owner: String,
    val project: String,
    val title: String,
    /** Until the server knows the project. */
    val listing: Listing? = null,
    /** The file of a picture that the project does not have yet. */
    val cover: String? = null,
    val fileName: String,
    val source: GameSourceKind,
    val files: List<Stored>,
    val packed: PackedGame? = null,
    /** Somebody stopped it, so it does not go on by itself. */
    val isStopped: Boolean = false,
) {
    /** Something of the project is still to be made. */
    val isNew: Boolean get() = listing != null || cover != null

    @Serializable
    data class Stored(
        val path: String,
        val bytes: Long,
        /** Its name in the folder. */
        val name: String,
    )

    @Serializable
    data class Listing(
        val title: String,
        val description: String,
        val category: String,
        val online: Boolean,
        val capacity: Int,
        val guests: Boolean,
        val language: String,
    ) {
        val manifest: GameManifest
            get() =
                GameManifest(
                    title = title,
                    description = description,
                    category = GameCategory.of(category) ?: GameCategory.Other,
                    online = online,
                    capacity = capacity,
                    guests = guests,
                    defaultLocale = language,
                )

        companion object {
            fun of(manifest: GameManifest) = Listing(
                manifest.title,
                manifest.description,
                manifest.category.wire,
                manifest.online,
                manifest.capacity,
                manifest.guests,
                manifest.defaultLocale,
            )
        }
    }

    fun files(folder: ImportFolder): List<GameFile> = files.map { GameFile(it.path, it.bytes, folder.file(it.name)) }

    fun game(folder: ImportFolder) = CheckedGame(folder.id, fileName, source, GameSize.of(files.map { it.path to it.bytes }), title)

    /** @throws IOException when the phone is full. */
    fun save(folder: ImportFolder) {
        val next = folder.file("$NAME.new")
        next.writeText(JSON.encodeToString(serializer(), this))
        if (!next.renameTo(folder.file(NAME))) throw IOException("The upload could not be remembered")
    }

    companion object {
        const val NAME = "upload.json"
        const val ARCHIVE = "game.zip"
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Null when there is none, or when the end of the app left it without some of its files. */
        fun load(folder: ImportFolder): UploadRecord? {
            val text =
                try {
                    folder.file(NAME).takeIf(File::isFile)?.readText() ?: return null
                } catch (_: IOException) {
                    return null
                }
            val record = runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull() ?: return null
            return record.takeIf { it.files.isNotEmpty() && it.files(folder).all { file -> file.file.length() == file.bytes } }
        }
    }
}
