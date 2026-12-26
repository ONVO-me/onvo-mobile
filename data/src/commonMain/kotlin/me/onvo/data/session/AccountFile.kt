package me.onvo.data.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * One file for what an account wrote and did not send yet. It is no cache: nothing else holds
 * these texts. There is never a file of more than one account.
 */
internal class AccountFile(
    /** In the private storage of the app, outside of backups. Null keeps nothing. */
    private val folder: Path?,
    private val io: CoroutineDispatcher,
    private val files: FileSystem = SystemFileSystem,
) {
    private val lock = Mutex()

    /** Reads the file of [account] and deletes all others. */
    suspend fun open(account: String): String? = work { folder ->
        val own = file(folder, account)
        if (files.exists(folder)) files.list(folder).filter { it.name != own.name }.forEach { files.delete(it, mustExist = false) }
        if (files.exists(own)) files.source(own).buffered().use { it.readString() } else null
    }

    /** Null removes the file. The old text stays when the new one can not be written. */
    suspend fun write(
        account: String,
        text: String?,
    ) {
        work { folder ->
            val own = file(folder, account)
            if (text == null) {
                files.delete(own, mustExist = false)
            } else {
                files.createDirectories(folder)
                val draft = Path(folder, own.name + ".new")
                files.sink(draft).buffered().use { it.writeString(text) }
                files.atomicMove(draft, own)
            }
        }
    }

    suspend fun clear() {
        work { folder -> if (files.exists(folder)) files.list(folder).forEach { files.delete(it, mustExist = false) } }
    }

    private suspend fun <T> work(block: (Path) -> T): T? {
        val folder = folder ?: return null
        return lock.withLock {
            withContext(io) {
                try {
                    block(folder)
                } catch (_: IOException) {
                    // A full or broken disk costs the copy, not the message on screen.
                    null
                }
            }
        }
    }

    /** IDs are numbers. Anything else must not leave the folder. */
    private fun file(
        folder: Path,
        account: String,
    ) = Path(folder, account.filter { it.isLetterOrDigit() || it == '_' } + ".json")
}
