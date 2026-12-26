package me.onvo.domain.build

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One folder for each account and game: `edits.json` and the pictures picked for it. */
class FileEditStore(
    private val root: File,
    private val io: CoroutineDispatcher,
) : EditStore {
    /** Writing and tidying up never overlap. */
    private val turn = Mutex()

    override suspend fun load(account: String, game: String): ProjectEdits? = inTurn { read(folder(account, game)) }

    override suspend fun save(account: String, edits: ProjectEdits) {
        inTurn {
            val folder = folder(account, edits.id)
            quietly {
                folder.mkdirs()
                write(File(folder, EDITS), EditsJson.write(edits).encodeToByteArray())
            }
        }
    }

    override suspend fun forget(account: String, game: String) {
        inTurn { File(folder(account, game), EDITS).delete() }
    }

    override suspend fun add(account: String, game: String, picture: ByteArray): String? = inTurn {
        quietly {
            val folder = folder(account, game).apply { mkdirs() }
            val name = UUID.randomUUID().toString() + ".jpg"
            write(File(folder, name), picture)
            name
        }
    }

    override suspend fun read(account: String, game: String, file: String): ByteArray? = inTurn { quietly { place(account, game, file).readBytes() } }

    override fun picture(account: String, game: String, file: String): String = place(account, game, file).toURI().toString()

    override suspend fun remove(account: String, game: String) {
        inTurn { folder(account, game).deleteRecursively() }
    }

    override suspend fun all(account: String): List<ProjectEdits> = inTurn {
        File(root, safe(account)).listFiles().orEmpty().mapNotNull { folder ->
            val edits = read(folder)
            if (edits == null) {
                folder.deleteRecursively()
            } else {
                val needed = edits.pickedFiles + EDITS
                folder.listFiles().orEmpty().filterNot { it.name in needed }.forEach { it.delete() }
            }
            edits
        }
    }

    override suspend fun keepOnly(account: String?) {
        inTurn {
            if (account == null) {
                root.deleteRecursively()
            } else {
                root.listFiles().orEmpty().filterNot { it.name == safe(account) }.forEach { it.deleteRecursively() }
            }
        }
    }

    private fun read(folder: File): ProjectEdits? {
        val edits = quietly { EditsJson.read(File(folder, EDITS).readText()) } ?: return null
        // A picture that did not make it to the disk can not be saved either.
        val art = edits.artwork.filter { art -> art.file?.let { File(folder, safe(it)).isFile } ?: true }
        return edits.copy(artwork = art.toPersistent()).takeIf { it.hasChanges }
    }

    /** A half-written file never takes the place of a good one. */
    private fun write(target: File, bytes: ByteArray) {
        val fresh = File(target.parentFile, target.name + ".new")
        fresh.writeBytes(bytes)
        if (!fresh.renameTo(target)) {
            target.delete()
            if (!fresh.renameTo(target)) throw IOException("Could not write ${target.name}")
        }
    }

    private fun folder(account: String, game: String) = File(File(root, safe(account)), safe(game))

    private fun place(account: String, game: String, file: String) = File(folder(account, game), safe(file))

    private suspend fun <T> inTurn(work: () -> T): T = withContext(io) { turn.withLock { work() } }

    private fun <T> quietly(work: () -> T): T? = try {
        work()
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // Edits of a newer or broken version.
        null
    }

    private companion object {
        const val EDITS = "edits.json"

        /** Names from outside never become a way to another folder. */
        fun safe(name: String): String =
            name.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_.") it else '_' }.joinToString("").replace("..", "_")
    }
}
