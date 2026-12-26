package me.onvo.play.bundles

import java.io.Closeable
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import me.onvo.play.contract.PlayError
import me.onvo.play.network.WebAddress
import me.onvo.play.storage.ReadableFile

/**
 * The files of one game, checked and open. They stay readable until [close], and the store does
 * not remove them meanwhile. Everything here may be used from any thread.
 */
class InstalledGame internal constructor(
    private val files: GameFiles,
) : Closeable {
    private val isClosed = AtomicBoolean()

    /** Opens files that lie one after the other, in the order of the list, in the file `content`. */
    constructor(list: List<GameArchive.File>, content: File) : this(GameFiles.open(list, content))

    init {
        check(files.retain()) { "The files are closed already" }
    }

    /** Paths relative to the folder of the game, with their sizes. */
    val list: List<GameArchive.File> get() = files.list

    /** A game that is one script instead of a website. */
    val isScript: Boolean get() = files.list.firstOrNull()?.path == "game.js"

    /** The same open files for one more holder. */
    internal fun shared() = InstalledGame(files)

    internal fun isSameAs(other: InstalledGame) = files === other.files

    /** The open files, for whoever only wants to know whether they are still in use. */
    internal val holder: GameFiles get() = files

    /**
     * The answer to a request of the page, or null when there is no such file.
     * @param url any address. Only those in [folder] can be a file.
     * @param range the header of that name.
     */
    fun answer(
        url: String,
        range: String? = null,
    ): GameFileAnswer? {
        // Games put a version or the time behind a name, to get around caches.
        val location = url.substringBefore('#').substringBefore('?')
        if (!location.startsWith(folder)) return null
        val path = WebAddress.decode(location.substring(folder.length)) ?: return null
        val place = files.places[path] ?: return null
        return GameFileAnswer(MediaType.of(path), place, ByteRange.of(range, place.count), files.content)
    }

    /** The game stopped. What still reads gets an error, and the store may remove the files. */
    override fun close() {
        if (isClosed.compareAndSet(false, true)) files.release()
    }

    companion object {
        /**
         * The address of the folder with the game's files, and of the page itself. The name never
         * resolves (RFC 6761), so even a request that nobody answers goes nowhere. It is `https`
         * because web views do not let pages fetch from schemes they do not know.
         */
        const val folder = "https://game.invalid/"
    }
}

/** The open files behind all [InstalledGame]s of one release. The last one to close them ends it. */
internal class GameFiles(
    val list: List<GameArchive.File>,
    val content: ReadableFile,
) {
    class Place(
        val start: Long,
        val count: Long,
    )

    /**
     * Where each file lies in [content]. Their names never reach the file system, which has rules
     * of its own for letters, length and folders.
     */
    val places: Map<String, Place>
    private var holders = 0
    private var isClosed = false

    init {
        val places = HashMap<String, Place>(list.size * 2)
        var start = 0L
        for (file in list) {
            places[file.path] = Place(start, file.bytes)
            start += file.bytes
        }
        this.places = places
        if (start != content.size || list.any { it.bytes < 0 }) {
            content.close()
            throw PlayError("wrong_release")
        }
    }

    /** False when the files were closed meanwhile. */
    @Synchronized
    fun retain(): Boolean {
        if (!isClosed) holders += 1
        return !isClosed
    }

    @Synchronized
    fun release() {
        holders -= 1
        if (holders > 0) return
        isClosed = true
        content.close()
    }

    /** The files for one more holder. Null when the last one has just closed them. */
    @Synchronized
    fun share(): InstalledGame? = if (isClosed) null else InstalledGame(this)

    @get:Synchronized
    val isOpen: Boolean get() = !isClosed

    companion object {
        /** Requests of one page come from several threads. */
        private const val LANES = 3

        fun open(
            list: List<GameArchive.File>,
            content: File,
        ) = GameFiles(list, ReadableFile(content, LANES))
    }
}
