package me.onvo.play.storage

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import me.onvo.play.bundles.RandomBytes
import me.onvo.play.contract.PlayError

/**
 * A file that can be read at any place and from any thread. It stays readable until it is closed,
 * even when somebody deletes it.
 */
class ReadableFile(
    file: File,
    /** Reads that may run at the same time. */
    lanes: Int = 1,
) : Closeable,
    RandomBytes {
    // Not a FileChannel: that one closes for good when a thread is interrupted while it reads.
    private val handles = open(file, lanes)
    private val turn = AtomicInteger()

    val size: Long = guarded { handles[0].length() }

    /** Exactly `count` bytes, or an error. */
    override fun read(
        start: Long,
        count: Int,
    ): ByteArray {
        checkRange(start, count)
        return ByteArray(count).also { read(start, it, 0, count) }
    }

    /** Fills a piece of `target` completely, or throws. */
    fun read(
        start: Long,
        target: ByteArray,
        offset: Int,
        count: Int,
    ) {
        checkRange(start, count)
        val handle = handles[(turn.getAndIncrement() and Int.MAX_VALUE) % handles.size]
        guarded {
            synchronized(handle) {
                handle.seek(start)
                handle.readFully(target, offset, count)
            }
        }
    }

    /** The whole file, piece by piece. The array is used again for the next piece. */
    inline fun forEachChunk(
        count: Int,
        body: (bytes: ByteArray, count: Int) -> Unit,
    ) {
        val chunk = ByteArray(minOf(count.toLong(), size).toInt())
        var start = 0L
        while (start < size) {
            val part = minOf(chunk.size.toLong(), size - start).toInt()
            read(start, chunk, 0, part)
            body(chunk, part)
            start += part
        }
    }

    override fun close() = handles.forEach { runCatching { it.close() } }

    private fun checkRange(
        start: Long,
        count: Int,
    ) {
        if (start < 0 || count < 0 || start > size - count) throw PlayError("storage_unavailable")
    }

    private companion object {
        fun open(
            file: File,
            lanes: Int,
        ): List<RandomAccessFile> {
            val handles = ArrayList<RandomAccessFile>(lanes)
            try {
                repeat(lanes) { handles += RandomAccessFile(file, "r") }
            } catch (error: IOException) {
                handles.forEach { runCatching { it.close() } }
                throw StorageFailure.of(error)
            }
            return handles
        }

        inline fun <T> guarded(work: () -> T): T = try {
            work()
        } catch (error: IOException) {
            throw StorageFailure.of(error)
        }
    }
}

/** A file that is written from start to end. It knows a full disk from other trouble. */
class WritableFile(
    file: File,
    /** Keeps what the file holds and goes on behind it. */
    isContinued: Boolean = false,
) : Closeable {
    /** Bytes in the file. */
    var count = if (isContinued) file.length() else 0L
        private set

    private val output = guarded { FileOutputStream(file, isContinued) }

    fun write(
        bytes: ByteArray,
        start: Int = 0,
        count: Int = bytes.size - start,
    ) {
        guarded { output.write(bytes, start, count) }
        this.count += count
    }

    /** Returns when the bytes are on the disk, so that a rename can not overtake them. */
    fun finish() = guarded { output.fd.sync() }

    override fun close() {
        runCatching { output.close() }
    }

    private inline fun <T> guarded(work: () -> T): T = try {
        work()
    } catch (error: IOException) {
        throw StorageFailure.of(error)
    }
}

internal object StorageFailure {
    // The JDK and Android both put the words of the system into the message.
    private val fullDisk = listOf("ENOSPC", "No space left", "EDQUOT", "quota exceeded")

    /** The system's word for a full disk, or for anything else that kept it from working. */
    fun of(error: Throwable): PlayError {
        if (error is PlayError) return error
        val messages = generateSequence(error) { it.cause }.take(5).mapNotNull { it.message }
        val isFull = messages.any { message -> fullDisk.any { message.contains(it, ignoreCase = true) } }
        return PlayError(if (isFull) "storage_full" else "storage_unavailable")
    }
}
