package me.onvo.play.crypto

import java.security.MessageDigest

/** The lowercase hex digest that names a game's release, an archive or an old bundle. */
object SHA256Digest {
    fun hex(data: ByteArray): String = SHA256Hasher().apply { update(data) }.finalize()

    /** The bytes themselves as text, without hashing. */
    fun hexEncoding(bytes: ByteArray): String {
        val text = CharArray(bytes.size * 2)
        bytes.forEachIndexed { index, byte ->
            text[index * 2] = DIGITS[byte.toInt() shr 4 and 15]
            text[index * 2 + 1] = DIGITS[byte.toInt() and 15]
        }
        return text.concatToString()
    }

    private const val DIGITS = "0123456789abcdef"
}

/** SHA-256 of something that arrives in pieces. */
class SHA256Hasher {
    private val state = MessageDigest.getInstance("SHA-256")

    fun update(
        bytes: ByteArray,
        start: Int = 0,
        count: Int = bytes.size - start,
    ) = state.update(bytes, start, count)

    /** Ends the digest. The hasher starts over after this. */
    fun finalize(): String = SHA256Digest.hexEncoding(state.digest())
}
