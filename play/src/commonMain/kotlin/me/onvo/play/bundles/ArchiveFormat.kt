package me.onvo.play.bundles

import me.onvo.play.contract.PlayError

/** Reads `count` bytes at a place, or throws. */
internal fun interface RandomBytes {
    fun read(
        start: Long,
        count: Int,
    ): ByteArray
}

/**
 * The container of a game's files: a ZIP with one entry called `data`, stored without compression
 * and encrypted the WinZip way (AE-2 with AES-256). The files lie in it one after the other; their
 * names and sizes are only in the [GameArchive].
 *
 * Reading and writing both follow what is declared here.
 *
 *     local header   30 bytes, "data", extra field with the kind of encryption
 *     salt           16 bytes
 *     verifier        2 bytes, tells a wrong key early
 *     ciphertext     as long as the files together
 *     code           10 bytes, the start of HMAC-SHA1 over the ciphertext
 *     directory      46 bytes, "data", the same extra field; the only place with reliable sizes
 *     end            22 bytes, points at the directory
 */
internal object ArchiveFormat {
    const val saltBytes = 16
    const val verifierBytes = 2
    const val codeBytes = 10

    /** What the server allows an archive to be larger than its files. */
    const val maximumOverhead = 1024
    const val keyRounds = 1000

    private val entryName = "data".encodeToByteArray()
    private const val localSignature = 0x04034B50L
    private const val directorySignature = 0x02014B50L
    private const val endSignature = 0x06054B50L
    private const val localHeaderBytes = 30
    private const val directoryBytes = 46
    private const val endBytes = 22

    /** The compression method of an encrypted entry. The real one stands in the extra field. */
    private const val encryptedMethod = 99
    private const val encryptionField = 0x9901

    /** Version 2 of the scheme, "AE", 256 bit, stored. */
    private val encryption = byteArrayOf(2, 0, 'A'.code.toByte(), 'E'.code.toByte(), 3, 0, 0)
    private const val encryptedFlag = 1

    fun isKey(key: String): Boolean = isReleaseDigest(key)

    // Reading

    /**
     * Finds the encrypted data. Nothing in the file is believed before it fits with the rest.
     * @param plainBytes what the entry has to hold.
     * @return where the salt begins.
     */
    fun locateData(
        file: RandomBytes,
        size: Long,
        plainBytes: Long,
    ): Long {
        val tailStart = maxOf(0, size - maximumOverhead)
        val tail = ByteRecord(file.read(tailStart, (size - tailStart).toInt()))
        val end = findEnd(tail)
        val encryptedBytes = encryptedBytes(plainBytes)
        val directoryStart = tail.uint32(end + 16) - tailStart
        // One entry on one disk, and its record ends where the end record begins.
        require(tail.uint32(end + 4) == 0L && tail.uint16(end + 8) == 1 && tail.uint16(end + 10) == 1)
        require(directoryStart >= 0 && directoryStart + tail.uint32(end + 12) == end.toLong())
        val directory = directoryStart.toInt()
        require(tail.uint32(directory) == directorySignature)
        require(tail.uint16(directory + 8) and encryptedFlag != 0 && tail.uint16(directory + 10) == encryptedMethod)
        require(tail.uint32(directory + 20) == encryptedBytes && tail.uint32(directory + 24) == plainBytes)

        val nameBytes = tail.uint16(directory + 28)
        val extraBytes = tail.uint16(directory + 30)
        val name = directory + directoryBytes
        val extra = name + nameBytes
        require(extra + extraBytes + tail.uint16(directory + 32) == end)
        require(tail.bytes(name, nameBytes).contentEquals(entryName) && isEncryptedAsExpected(tail.bytes(extra, extraBytes)))

        val local = tail.uint32(directory + 42)
        require(local <= maximumOverhead && local + localHeaderBytes <= size)
        val header = ByteRecord(file.read(local, localHeaderBytes))
        // Its name and extra field may have other lengths than in the directory. Its sizes may be missing.
        val data = local + localHeaderBytes + header.uint16(26) + header.uint16(28)
        require(header.uint32(0) == localSignature && header.uint16(8) == encryptedMethod)
        require(data + encryptedBytes <= tailStart + directory)
        return data
    }

    /** The record is the last thing in the file, except for a comment whose length it knows. */
    private fun findEnd(tail: ByteRecord): Int {
        for (start in tail.count - endBytes downTo 0) {
            if (tail.uint32(start) == endSignature && start + endBytes + tail.uint16(start + 20) == tail.count) return start
        }
        throw PlayError("wrong_release")
    }

    private fun isEncryptedAsExpected(extra: ByteArray): Boolean {
        val fields = ByteRecord(extra)
        var start = 0
        while (start + 4 <= fields.count) {
            val length = fields.uint16(start + 2)
            if (fields.uint16(start) == encryptionField) return fields.bytes(start + 4, length).contentEquals(encryption)
            start += 4 + length
        }
        return false
    }

    private fun require(isTrue: Boolean) {
        if (!isTrue) throw PlayError("wrong_release")
    }

    // Writing

    /** Everything before the salt. */
    fun opening(plainBytes: Long): ByteArray = uint32(localSignature) + common(plainBytes) + entryName + extraField

    /** Everything after the code. */
    fun closing(plainBytes: Long): ByteArray {
        val start = opening(plainBytes).size + encryptedBytes(plainBytes)
        // Written by version 5.1 of the format, no comment, first disk, no attributes, at the start of the file.
        val directory = uint32(directorySignature) + uint16(51) + common(plainBytes) + ByteArray(14) + entryName + extraField
        return directory + uint32(endSignature) + uint32(0) + uint16(1) + uint16(1) +
            uint32(directory.size.toLong()) + uint32(start) + uint16(0)
    }

    /** The part that is the same in both headers. */
    private fun common(plainBytes: Long): ByteArray {
        val firstOfJanuary1980 = 0x00210000L
        // The checksum stays empty: with this kind of encryption the code takes its place.
        return uint16(51) + uint16(encryptedFlag) + uint16(encryptedMethod) + uint32(firstOfJanuary1980) + uint32(0) +
            uint32(encryptedBytes(plainBytes)) + uint32(plainBytes) + uint16(entryName.size) + uint16(extraField.size)
    }

    private val extraField: ByteArray get() = uint16(encryptionField) + uint16(encryption.size) + encryption

    private fun encryptedBytes(plainBytes: Long): Long = saltBytes + verifierBytes + plainBytes + codeBytes

    private fun uint16(value: Int) = ByteArray(2) { (value shr it * 8).toByte() }

    private fun uint32(value: Long) = ByteArray(4) { (value shr it * 8).toByte() }
}

/** Numbers at places that a stranger's file names, so every access is checked. */
private class ByteRecord(
    private val content: ByteArray,
) {
    val count: Int get() = content.size

    fun bytes(
        start: Int,
        count: Int,
    ): ByteArray {
        if (start < 0 || count < 0 || start > content.size - count) throw PlayError("wrong_release")
        return content.copyOfRange(start, start + count)
    }

    fun uint16(start: Int): Int = number(start, 2).toInt()

    fun uint32(start: Int): Long = number(start, 4)

    private fun number(
        start: Int,
        count: Int,
    ): Long {
        if (start < 0 || start > content.size - count) throw PlayError("wrong_release")
        var value = 0L
        for (index in count - 1 downTo 0) value = value shl 8 or (content[start + index].toLong() and 0xFF)
        return value
    }
}
