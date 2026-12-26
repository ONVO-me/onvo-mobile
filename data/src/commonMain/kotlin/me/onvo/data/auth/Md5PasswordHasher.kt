package me.onvo.data.auth

import me.onvo.domain.auth.PasswordHasher

/**
 * MD5 client-side password hashing. DECISIONS.md B.1 — kept for backend compat,
 * isolated here so we can swap to a `NoOpPasswordHasher` when the backend stops
 * requiring it.
 *
 * Pure-Kotlin MD5 implementation so commonMain works without platform crypto deps.
 */
class Md5PasswordHasher : PasswordHasher {
    override fun hash(plaintext: String): String {
        val bytes = plaintext.encodeToByteArray()
        return md5(bytes).toHexString()
    }

    private fun md5(input: ByteArray): ByteArray {
        val s =
            intArrayOf(
                7,
                12,
                17,
                22,
                7,
                12,
                17,
                22,
                7,
                12,
                17,
                22,
                7,
                12,
                17,
                22,
                5,
                9,
                14,
                20,
                5,
                9,
                14,
                20,
                5,
                9,
                14,
                20,
                5,
                9,
                14,
                20,
                4,
                11,
                16,
                23,
                4,
                11,
                16,
                23,
                4,
                11,
                16,
                23,
                4,
                11,
                16,
                23,
                6,
                10,
                15,
                21,
                6,
                10,
                15,
                21,
                6,
                10,
                15,
                21,
                6,
                10,
                15,
                21,
            )
        val k =
            intArrayOf(
                -680876936,
                -389564586,
                606105819,
                -1044525330,
                -176418897,
                1200080426,
                -1473231341,
                -45705983,
                1770035416,
                -1958414417,
                -42063,
                -1990404162,
                1804603682,
                -40341101,
                -1502002290,
                1236535329,
                -165796510,
                -1069501632,
                643717713,
                -373897302,
                -701558691,
                38016083,
                -660478335,
                -405537848,
                568446438,
                -1019803690,
                -187363961,
                1163531501,
                -1444681467,
                -51403784,
                1735328473,
                -1926607734,
                -378558,
                -2022574463,
                1839030562,
                -35309556,
                -1530992060,
                1272893353,
                -155497632,
                -1094730640,
                681279174,
                -358537222,
                -722521979,
                76029189,
                -640364487,
                -421815835,
                530742520,
                -995338651,
                -198630844,
                1126891415,
                -1416354905,
                -57434055,
                1700485571,
                -1894986606,
                -1051523,
                -2054922799,
                1873313359,
                -30611744,
                -1560198380,
                1309151649,
                -145523070,
                -1120210379,
                718787259,
                -343485551,
            )
        val msg = pad(input)
        var a0 = 1732584193
        var b0 = -271733879
        var c0 = -1732584194
        var d0 = 271733878
        for (chunk in 0 until msg.size / 64) {
            val m = IntArray(16) { wordAt(msg, chunk * 64 + it * 4) }
            var a = a0
            var b = b0
            var c = c0
            var d = d0
            for (i in 0 until 64) {
                val f: Int
                val g: Int
                when (i) {
                    in 0..15 -> {
                        f = (b and c) or (b.inv() and d)
                        g = i
                    }
                    in 16..31 -> {
                        f = (d and b) or (d.inv() and c)
                        g = (5 * i + 1) % 16
                    }
                    in 32..47 -> {
                        f = b xor c xor d
                        g = (3 * i + 5) % 16
                    }
                    else -> {
                        f = c xor (b or d.inv())
                        g = (7 * i) % 16
                    }
                }
                val temp = d
                d = c
                c = b
                b += rotateLeft(a + f + k[i] + m[g], s[i])
                a = temp
            }
            a0 += a
            b0 += b
            c0 += c
            d0 += d
        }
        return intsToBytes(a0, b0, c0, d0)
    }

    private fun pad(input: ByteArray): ByteArray {
        val originalLen = input.size
        val newLen = (originalLen + 9 + 63) / 64 * 64
        val out = ByteArray(newLen)
        input.copyInto(out)
        out[originalLen] = 0x80.toByte()
        val bits = originalLen.toLong() * 8
        for (i in 0..7) {
            out[newLen - 8 + i] = (bits ushr (8 * i)).toByte()
        }
        return out
    }

    private fun wordAt(
        bytes: ByteArray,
        offset: Int,
    ): Int = (bytes[offset].toInt() and 0xff) or
        ((bytes[offset + 1].toInt() and 0xff) shl 8) or
        ((bytes[offset + 2].toInt() and 0xff) shl 16) or
        ((bytes[offset + 3].toInt() and 0xff) shl 24)

    private fun rotateLeft(
        value: Int,
        bits: Int,
    ): Int = (value shl bits) or (value ushr (32 - bits))

    private fun intsToBytes(vararg ints: Int): ByteArray {
        val out = ByteArray(ints.size * 4)
        var idx = 0
        for (v in ints) {
            for (i in 0..3) {
                out[idx++] = (v ushr (8 * i)).toByte()
            }
        }
        return out
    }

    private fun ByteArray.toHexString(): String {
        val hex = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val b = this[i].toInt() and 0xff
            hex[i * 2] = digits[b ushr 4]
            hex[i * 2 + 1] = digits[b and 0x0f]
        }
        return hex.concatToString()
    }
}

/** Identity hasher — used when backend stops requiring MD5. */
class NoOpPasswordHasher : PasswordHasher {
    override fun hash(plaintext: String): String = plaintext
}
