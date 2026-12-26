package me.onvo.play.bundles

import java.nio.ByteBuffer
import java.nio.ByteOrder
import me.onvo.play.crypto.AES256
import me.onvo.play.crypto.HMACSHA1
import me.onvo.play.crypto.PBKDF2

/**
 * Encryption and authentication of one archive. Both directions are the same work: the data is
 * combined with a key stream, and the code covers the encrypted side.
 */
internal class ArchiveCipher(
    key: String,
    salt: ByteArray,
    /** The largest piece that is handed in at once. */
    chunkBytes: Int,
) {
    /** Tells a wrong key before any work is done. */
    val verifier: ByteArray
    private val blocks: AES256
    private val code: HMACSHA1

    /** The number of the next block of the key stream. */
    private var counter = 1L

    // The same memory for every piece of the game.
    private val counters = ByteArray((chunkBytes + 15) / 16 * 16)
    private val stream = ByteArray(counters.size)
    private val counterWords = ByteBuffer.wrap(counters).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
    private val streamWords = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()

    init {
        val bytes = PBKDF2.key(key.encodeToByteArray(), salt, ArchiveFormat.keyRounds, 64 + ArchiveFormat.verifierBytes)
        blocks = AES256(bytes.copyOfRange(0, 32))
        code = HMACSHA1(bytes.copyOfRange(32, 64))
        verifier = bytes.copyOfRange(64, bytes.size)
    }

    /** @param count a multiple of 16, except for the last piece. */
    fun decrypt(
        chunk: ByteArray,
        count: Int = chunk.size,
    ) {
        code.update(chunk, 0, count)
        combineWithKeyStream(chunk, count)
    }

    fun encrypt(
        chunk: ByteArray,
        count: Int = chunk.size,
    ) {
        combineWithKeyStream(chunk, count)
        code.update(chunk, 0, count)
    }

    /** The code of everything so far. */
    fun finish(): ByteArray = code.finalize().copyOf(ArchiveFormat.codeBytes)

    /** The common libraries count these blocks from the other end, so the counters are encrypted here. */
    private fun combineWithKeyStream(
        chunk: ByteArray,
        count: Int,
    ) {
        // Nothing is left for the last piece when a game ends with a whole one.
        if (count == 0) return
        val blockCount = (count + 15) / 16
        for (index in 0 until blockCount) counterWords.put(index * 2, counter + index)
        counter += blockCount
        blocks.encrypt(counters, stream, blockCount * 16)

        val words = count / 8
        val content = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
        for (index in 0 until words) content.put(index, content.get(index) xor streamWords.get(index))
        for (index in words * 8 until count) chunk[index] = (chunk[index].toInt() xor stream[index].toInt()).toByte()
    }
}
