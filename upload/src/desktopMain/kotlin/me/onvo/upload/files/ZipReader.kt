package me.onvo.upload.files

import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import me.onvo.upload.ImportProblem

/**
 * Reads a ZIP: stored and deflated files, no password, no ZIP64. Sizes in an archive are claims by
 * whoever made it, so the caller limits them and unpacking stops at the claimed size.
 *
 * The readers of Java are not used because they trust the headers between the files, which may say
 * something else than the directory that was checked.
 */
class ZipReader(
    file: File,
) : Closeable {
    class Entry internal constructor(
        val path: String,
        val size: Long,
        val compressedSize: Long,
        internal val method: Int,
        internal val crc: Long,
        internal val header: Long,
    ) {
        /** What the limit has to count. */
        val countedSize: Long get() = if (method == STORED) maxOf(size, compressedSize) else size
    }

    private val input = RandomAccessFile(file, "r")
    private val length = input.length()
    val entries: List<Entry>

    init {
        try {
            entries = readDirectory()
        } catch (error: Throwable) {
            input.close()
            throw error
        }
    }

    override fun close() = input.close()

    /**
     * Writes one file of the archive.
     * @param check runs between the pieces and may throw to stop.
     */
    fun unpack(
        entry: Entry,
        output: OutputStream,
        check: () -> Unit = {},
    ) {
        val header = read(entry.header, HEADER)
        if (header.u32(0) != 0x04034B50L) throw damaged()
        val start = entry.header + HEADER + header.u16(26) + header.u16(28)
        if (start + entry.compressedSize > length) throw damaged()

        val crc = CRC32()
        var size = 0L

        fun take(
            piece: ByteArray,
            count: Int,
        ) {
            check()
            size += count
            if (size > entry.size) throw damaged()
            crc.update(piece, 0, count)
            output.write(piece, 0, count)
        }

        val packed = ByteArray(PIECE)
        var rest = entry.compressedSize
        input.seek(start)

        fun nextPacked(): Int {
            val count = input.read(packed, 0, minOf(rest, PIECE.toLong()).toInt())
            if (count <= 0) throw damaged()
            rest -= count
            return count
        }

        when (entry.method) {
            STORED -> while (rest > 0) take(packed, nextPacked())
            DEFLATED -> {
                val inflater = Inflater(true)
                try {
                    val plain = ByteArray(PIECE)
                    while (!inflater.finished()) {
                        val count = inflater.inflate(plain)
                        if (count > 0) {
                            take(plain, count)
                        } else if (inflater.needsDictionary()) {
                            throw damaged()
                        } else if (inflater.needsInput() && !inflater.finished()) {
                            if (rest == 0L) throw damaged()
                            inflater.setInput(packed, 0, nextPacked())
                        }
                    }
                } catch (error: DataFormatException) {
                    throw damaged(error)
                } finally {
                    inflater.end()
                }
            }
            else -> throw damaged()
        }
        if (size != entry.size || crc.value != entry.crc) throw damaged()
    }

    private fun readDirectory(): List<Entry> {
        val end = findEnd() ?: throw damaged()
        val record = read(end, END)
        val count = record.u16(10)
        val start = record.u32(16)
        if (record.u16(4) != 0 || count == 0xFFFF || start == 0xFFFF_FFFFL || start > end) throw damaged()
        if (end - start > DIRECTORY) throw ImportException(ImportProblem.TooLarge)
        val directory = read(start, (end - start).toInt())
        val found = ArrayList<Entry>(count)
        var at = 0
        repeat(count) {
            if (at + ENTRY > directory.size || directory.u32(at) != 0x02014B50L) throw damaged()
            val nameEnd = at + ENTRY + directory.u16(at + 28)
            // The lowest bit stands for a password.
            if (directory.u16(at + 8) and 1 != 0 || nameEnd > directory.size) throw damaged()
            found +=
                Entry(
                    path = name(directory, at + ENTRY, nameEnd),
                    size = directory.u32(at + 24),
                    compressedSize = directory.u32(at + 20),
                    method = directory.u16(at + 10),
                    crc = directory.u32(at + 16),
                    header = directory.u32(at + 42),
                )
            at = nameEnd + directory.u16(at + 30) + directory.u16(at + 32)
        }
        return found
    }

    /** The end record sits behind an optional comment of up to 65,535 bytes. */
    private fun findEnd(): Long? {
        if (length < END) return null
        val size = minOf(length, END + 65_535L).toInt()
        val tail = read(length - size, size)
        for (at in size - END downTo 0) if (tail.u32(at) == 0x06054B50L) return length - size + at
        return null
    }

    private fun read(
        at: Long,
        count: Int,
    ): ByteArray {
        if (at < 0 || at + count > length) throw damaged()
        val bytes = ByteArray(count)
        input.seek(at)
        input.readFully(bytes)
        return bytes
    }

    private companion object {
        const val STORED = 0
        const val DEFLATED = 8
        const val HEADER = 30
        const val ENTRY = 46
        const val END = 22
        const val PIECE = 64 * 1024

        /** Far more than the names of all files that a game may have. */
        const val DIRECTORY = 16L shl 20

        fun damaged(cause: Throwable? = null) = ImportException(ImportProblem.BadArchive, cause)

        /** Many tools write UTF-8 without setting the flag for it, so the flag is not asked. */
        fun name(
            bytes: ByteArray,
            from: Int,
            to: Int,
        ): String = try {
            Charsets.UTF_8
                .newDecoder()
                .decode(ByteBuffer.wrap(bytes, from, to - from))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, from, to - from, Charsets.ISO_8859_1)
        }

        fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

        fun ByteArray.u32(at: Int): Long = u16(at).toLong() or (u16(at + 2).toLong() shl 16)
    }
}
