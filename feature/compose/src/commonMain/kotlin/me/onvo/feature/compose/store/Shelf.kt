package me.onvo.feature.compose.store

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/** Something a person made that is not published yet. */
@Immutable
@Serializable
data class Saved<T>(
    val id: String,
    /** The account it belongs to. Null when the app started without knowing who is signed in. */
    val owner: String? = null,
    /** Milliseconds since 1970. */
    val savedAt: Long = 0,
    val status: Status = Status.Draft,
    val content: T,
)

@Serializable
sealed interface Status {
    /** Still being written. */
    @Serializable
    @SerialName("draft")
    data object Draft : Status

    /** Finished, and waits for its turn or for a connection. */
    @Serializable
    @SerialName("queued")
    data object Queued : Status

    /** The request left at this time. Nobody knows if it arrived when the app ends now. */
    @Serializable
    @SerialName("sending")
    data class Sending(
        val since: Long,
    ) : Status

    /** Needs the person. */
    @Serializable
    @SerialName("failed")
    data class Failed(
        /** The name of the problem. */
        val problem: String,
    ) : Status
}

val Saved<*>.isDraft: Boolean get() = status == Status.Draft

/** Finished, and goes out by itself. */
val Saved<*>.isInLine: Boolean get() = status == Status.Queued || status is Status.Sending

/**
 * Keeps unfinished and unsent things in files, so that neither a crash nor an empty battery costs a
 * text. Pictures lie in files of their own beside them. Nothing here goes into a backup.
 *
 * Writes happen in the order they are asked for.
 */
class Shelf<T>(
    private val files: FileSystem,
    private val root: Path,
    serializer: KSerializer<T>,
    private val io: CoroutineDispatcher,
    /** The names of the files that [Saved.content] needs. */
    private val filesOf: (T) -> Set<String>,
    /** Drafts older than this are gone. */
    private val draftLifetime: Duration = Duration.INFINITE,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val format = Saved.serializer(serializer)
    private val lock = Mutex()
    private var isRead = false

    /** Taken away for good. A late write must not bring them back. */
    private val gone = mutableSetOf<String>()
    private val current = MutableStateFlow<ImmutableList<Saved<T>>>(persistentListOf())

    /** The newest first. Empty until [open]. */
    val entries: StateFlow<ImmutableList<Saved<T>>> = current.asStateFlow()

    operator fun get(id: String): Saved<T>? = current.value.firstOrNull { it.id == id }

    /**
     * Reads what is there. What belongs to another account is deleted: there is one login at a time.
     *
     * @param owner null while the app does not know who is signed in.
     */
    suspend fun open(owner: String?) = locked {
        if (!isRead) {
            isRead = true
            current.value = readAll()
        }
        if (owner != null) {
            val (own, foreign) = current.value.partition { it.owner == null || it.owner == owner }
            foreign.forEach(::delete)
            current.value = own.map { if (it.owner == null) it.copy(owner = owner).also(::write) else it }.toImmutableList()
        }
    }

    /** Writes a new entry, or a new version of one. The time of an entry that is sent stays the same. */
    suspend fun put(entry: Saved<T>) = locked { store(entry.copy(savedAt = now())) }

    /** Null when it is no longer there. */
    suspend fun update(
        id: String,
        change: (Saved<T>) -> Saved<T>,
    ): Saved<T>? = locked { get(id)?.let(change)?.also(::store) }

    /** @param forGood false lets a later [put] write it again. */
    suspend fun remove(
        id: String,
        forGood: Boolean = true,
    ) = locked {
        if (forGood) gone += id
        get(id)?.let(::delete)
        publish(current.value.filterNot { it.id == id })
    }

    /** For signing out. */
    suspend fun wipe() = locked {
        gone += current.value.map { it.id }
        current.value = persistentListOf()
        attempt { files.deleteRecursively(root) }
    }

    /** Gives the name of the new file. Null when the phone has no space left. */
    suspend fun addFile(
        bytes: ByteArray,
        extension: String,
    ): String? = locked {
        val name = newId() + "." + extension
        name.takeIf { attempt { replace(root / name, bytes) } }
    }

    suspend fun read(name: String): ByteArray? = withContext(io) {
        try {
            files.read(root / name) { readByteArray() }
        } catch (_: IOException) {
            null
        }
    }

    /** For an image view. */
    fun path(name: String): String = (root / name).toString()

    // Everything below runs while the lock is held.

    private fun store(entry: Saved<T>) {
        if (entry.id in gone) return
        val dropped = get(entry.id)?.let { filesOf(it.content) }.orEmpty() - filesOf(entry.content)
        write(entry)
        dropped.forEach { attempt { files.delete(root / it) } }
        publish(current.value.filterNot { it.id == entry.id } + entry)
    }

    private fun write(entry: Saved<T>) {
        attempt { replace(root / (entry.id + JSON), json.encodeToString(format, entry).encodeToByteArray()) }
    }

    /** Never half a file: a crash in between leaves the old one. */
    private fun replace(
        path: Path,
        bytes: ByteArray,
    ) {
        files.createDirectories(root)
        val new = root / (path.name + ".new")
        files.write(new) { write(bytes) }
        files.atomicMove(new, path)
    }

    private fun delete(entry: Saved<T>) {
        attempt { files.delete(root / (entry.id + JSON)) }
        filesOf(entry.content).forEach { attempt { files.delete(root / it) } }
    }

    private fun publish(entries: List<Saved<T>>) {
        current.value = entries.sortedByDescending { it.savedAt }.toImmutableList()
    }

    private fun readAll(): ImmutableList<Saved<T>> {
        val all = files.listOrNull(root).orEmpty()
        val oldest = if (draftLifetime.isInfinite()) Long.MIN_VALUE else now() - draftLifetime.inWholeMilliseconds
        val entries = all.filter { it.name.endsWith(JSON) }.mapNotNull(::readEntry).filter { !it.isDraft || it.savedAt >= oldest }
        // Pictures of an entry that was never written, and files of an older version of the app.
        val needed = entries.flatMap { filesOf(it.content) + (it.id + JSON) }.toSet()
        all.filter { it.name !in needed }.forEach { attempt { files.deleteRecursively(it) } }
        return entries.sortedByDescending { it.savedAt }.toImmutableList()
    }

    private fun readEntry(path: Path): Saved<T>? = try {
        json.decodeFromString(format, files.read(path) { readUtf8() })
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private suspend fun <R> locked(block: () -> R): R = lock.withLock { withContext(io) { block() } }

    private inline fun attempt(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (_: IOException) {
        false
    }

    companion object {
        private const val JSON = ".json"
        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }

        @OptIn(ExperimentalUuidApi::class)
        fun newId(): String = Uuid.random().toString()

        fun <T> at(
            files: FileSystem,
            root: String,
            serializer: KSerializer<T>,
            io: CoroutineDispatcher,
            filesOf: (T) -> Set<String>,
            draftLifetime: Duration = Duration.INFINITE,
        ) = Shelf(files, root.toPath(), serializer, io, filesOf, draftLifetime)
    }
}
