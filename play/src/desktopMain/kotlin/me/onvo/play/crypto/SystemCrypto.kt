package me.onvo.play.crypto

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256 on independent blocks. The platform's provider uses the instructions of the processor.
 *
 * Only a key stream is made with it: the counters of an archive are encrypted, never its content.
 */
class AES256(
    key: ByteArray,
) {
    private val cipher = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }

    /** @param count a multiple of 16 bytes. */
    fun encrypt(
        blocks: ByteArray,
        output: ByteArray,
        count: Int = blocks.size,
    ) {
        val written = cipher.doFinal(blocks, 0, count, output, 0)
        check(written == count) { "The cipher held back a block" }
    }
}

class HMACSHA1(
    key: ByteArray,
) {
    private val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }

    fun update(
        bytes: ByteArray,
        start: Int = 0,
        count: Int = bytes.size - start,
    ) = mac.update(bytes, start, count)

    /** Ends the code. The next update starts a new one with the same key. */
    fun finalize(): ByteArray = mac.doFinal()
}

/** RFC 8018 with HMAC-SHA1. */
object PBKDF2 {
    fun key(
        password: ByteArray,
        salt: ByteArray,
        rounds: Int,
        count: Int,
    ): ByteArray {
        val code = HMACSHA1(password)
        val key = ByteArray(count)
        var filled = 0
        var block = 1
        while (filled < count) {
            code.update(salt)
            code.update(ByteArray(4) { (block shr (24 - it * 8)).toByte() })
            var last = code.finalize()
            val sum = last.copyOf()
            repeat(rounds - 1) {
                code.update(last)
                last = code.finalize()
                for (index in sum.indices) sum[index] = (sum[index].toInt() xor last[index].toInt()).toByte()
            }
            val part = minOf(sum.size, count - filled)
            sum.copyInto(key, filled, 0, part)
            filled += part
            block += 1
        }
        return key
    }
}
