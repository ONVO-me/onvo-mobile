package me.onvo.data.api

import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache

/**
 * The last good answers of a signed-in account, for reading without a connection.
 *
 * Every answer belongs to one account and one login. The newest request for a key owns its file, so
 * a slow old answer never replaces a newer one, and nothing is written after a sign-out.
 */
class ResponseCache(
    /** Null keeps nothing. */
    private val folder: Path?,
    private val io: CoroutineDispatcher,
    /** The account that is signed in now. */
    private val account: () -> String?,
    private val maxBytes: Long = 6L * 1024 * 1024,
    private val maxAge: Duration = 14.days,
    private val files: FileSystem = SystemFileSystem,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : SessionScopedCache {
    class Ticket internal constructor(
        internal val account: String,
        internal val key: String,
        internal val generation: Long,
    )

    private val lock = Mutex()
    private val latest = LinkedHashMap<Pair<String, String>, Ticket>()
    private var writesSinceTrim = 0

    /** Files of a login that is over are deleted before anything else happens. */
    @Volatile
    private var mustClear = false

    suspend fun begin(key: String): Ticket? {
        val account = account() ?: return null
        if (folder == null) return null
        val ticket = Ticket(account, key, SessionGeneration.current)
        lock.withLock {
            if (latest.size >= MAX_TICKETS) latest.remove(latest.keys.first())
            latest[account to key] = ticket
        }
        return ticket
    }

    suspend fun finish(
        ticket: Ticket,
        answer: String,
    ) = own(ticket) { file ->
        if (answer.length > maxBytes / 2) return@own
        file.parent?.let { files.createDirectories(it) }
        // Written beside it first, so that a process that ends halfway leaves the old answer.
        val draft = Path(file.toString() + ".new")
        files.sink(draft).buffered().use { it.writeString("${now()}\n${ticket.key}\n$answer") }
        files.atomicMove(draft, file)
        if (++writesSinceTrim >= TRIM_EVERY) {
            writesSinceTrim = 0
            trim()
        }
    }

    /** The account may not read this any more. */
    suspend fun forget(ticket: Ticket) = own(ticket) { file -> files.delete(file, mustExist = false) }

    suspend fun read(key: String): String? {
        val account = account() ?: return null
        val generation = SessionGeneration.current
        return disk {
            val text = files.source(file(account, key) ?: return@disk null).buffered().use { it.readString() }
            val time = text.substringBefore('\n').toLongOrNull() ?: return@disk null
            val rest = text.substringAfter('\n')
            // Two keys can share a file name.
            if (rest.substringBefore('\n') != key || now() - time > maxAge.inWholeMilliseconds) return@disk null
            rest.substringAfter('\n').takeIf { generation == SessionGeneration.current }
        }
    }

    private val clearScope = CoroutineScope(SupervisorJob() + io)

    override fun clearSession() {
        mustClear = true
        clearScope.launch { disk { } }
    }

    /** Deletes everything now. */
    suspend fun clear() {
        mustClear = true
        disk { }
    }

    private suspend fun own(
        ticket: Ticket,
        work: (Path) -> Unit,
    ) {
        disk {
            if (latest[ticket.account to ticket.key] !== ticket) return@disk
            latest.remove(ticket.account to ticket.key)
            if (ticket.generation != SessionGeneration.current || ticket.account != account()) return@disk
            file(ticket.account, ticket.key)?.let(work)
        }
    }

    /** One at a time. A full or broken disk only means that nothing is kept. */
    private suspend fun <T> disk(work: () -> T): T? = lock.withLock {
        withContext(io) {
            try {
                if (mustClear) {
                    mustClear = false
                    latest.clear()
                    folder?.let(::deleteAll)
                }
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun file(
        account: String,
        key: String,
    ): Path? = folder?.let { Path(it, hash(account), hash(key)) }

    private fun deleteAll(path: Path) {
        val about = files.metadataOrNull(path) ?: return
        if (about.isDirectory) files.list(path).forEach(::deleteAll)
        files.delete(path, mustExist = false)
    }

    /** Removes the oldest answers once all of them together are too large. */
    private fun trim() {
        val root = folder ?: return
        val all =
            files
                .list(root)
                .filter { files.metadataOrNull(it)?.isDirectory == true }
                .flatMap { files.list(it) }
                .map { file ->
                    val time = files.source(file).buffered().use { it.readLineTime() }
                    Triple(file, files.metadataOrNull(file)?.size ?: 0, time)
                }
        var total = all.sumOf { it.second }
        for ((file, size) in all.sortedBy { it.third }) {
            if (total <= maxBytes) break
            files.delete(file, mustExist = false)
            total -= size
        }
    }

    private fun kotlinx.io.Source.readLineTime(): Long {
        val start = StringBuilder()
        while (start.length < 20 && !exhausted()) {
            val char = readByte().toInt().toChar()
            if (char == '\n') break
            start.append(char)
        }
        return start.toString().toLongOrNull() ?: 0
    }

    private companion object {
        const val MAX_TICKETS = 128

        /** Trimming looks at every file, so it does not run with every write. */
        const val TRIM_EVERY = 25

        /** 64 bit FNV-1a. Only a file name: the key itself stands inside. */
        fun hash(text: String): String {
            var hash = -0x340d631b7bdddcdbL
            for (byte in text.encodeToByteArray()) {
                hash = (hash xor (byte.toLong() and 0xFF)) * 0x100000001b3L
            }
            return hash.toULong().toString(16).padStart(16, '0')
        }
    }
}
