package me.onvo.play.json

internal actual fun powersOfTen(
    lowest: Int,
    highest: Int,
): LongArray {
    val halves = LongArray(2 * (highest - lowest + 1))
    val one = BigUint.one()
    for (power in lowest..highest) {
        val whole = BigUint.pow10(if (power < 0) -power else power)
        val length = whole.bitLength()
        val scaled =
            when {
                power < 0 -> (one.shiftLeft(127 + length) + whole - one) / whole
                length <= 128 -> whole.shiftLeft(128 - length)
                else -> (whole + one.shiftLeft(length - 128) - one).shiftRight(length - 128)
            }
        check(scaled.bitLength() == 128)
        halves[2 * (power - lowest)] = scaled.shiftRight(64).toLong()
        halves[2 * (power - lowest) + 1] = scaled.toLong()
    }
    return halves
}

/** Minimal unsigned big-integer supporting exact 128-bit power-of-ten scaling on Kotlin/Native. */
private class BigUint private constructor(
    /** Little-endian 32-bit unsigned words, trimmed so the top word is non-zero (empty = 0). */
    private val words: IntArray,
) {
    fun bitLength(): Int {
        if (words.isEmpty()) return 0
        val top = words.last()
        return (words.size - 1) * 32 + (32 - top.countLeadingZeroBits())
    }

    fun toLong(): Long {
        val lo = if (words.isNotEmpty()) words[0].toLong() and MASK32 else 0L
        val hi = if (words.size >= 2) words[1].toLong() and MASK32 else 0L
        return (hi shl 32) or lo
    }

    fun shiftLeft(bits: Int): BigUint {
        if (words.isEmpty() || bits == 0) return this
        val wordShift = bits ushr 5
        val bitShift = bits and 31
        val out = IntArray(words.size + wordShift + if (bitShift == 0) 0 else 1)
        if (bitShift == 0) {
            words.copyInto(out, destinationOffset = wordShift)
        } else {
            var carry = 0
            for (i in words.indices) {
                val w = words[i]
                out[i + wordShift] = (w shl bitShift) or carry
                carry = w ushr (32 - bitShift)
            }
            out[words.size + wordShift] = carry
        }
        return fromTrimmed(out)
    }

    fun shiftRight(bits: Int): BigUint {
        val wordShift = bits ushr 5
        if (wordShift >= words.size) return ZERO
        val bitShift = bits and 31
        val out = IntArray(words.size - wordShift)
        if (bitShift == 0) {
            words.copyInto(out, startIndex = wordShift)
        } else {
            var carry = 0
            for (i in out.lastIndex downTo 0) {
                val w = words[i + wordShift]
                out[i] = (w ushr bitShift) or carry
                carry = w shl (32 - bitShift)
            }
        }
        return fromTrimmed(out)
    }

    operator fun plus(other: BigUint): BigUint {
        val n = maxOf(words.size, other.words.size)
        val out = IntArray(n + 1)
        var carry = 0L
        for (i in 0 until n) {
            val a = if (i < words.size) words[i].toLong() and MASK32 else 0L
            val b = if (i < other.words.size) other.words[i].toLong() and MASK32 else 0L
            val sum = a + b + carry
            out[i] = sum.toInt()
            carry = sum ushr 32
        }
        out[n] = carry.toInt()
        return fromTrimmed(out)
    }

    operator fun minus(other: BigUint): BigUint {
        val out = IntArray(words.size)
        var borrow = 0L
        for (i in words.indices) {
            val a = words[i].toLong() and MASK32
            val b = if (i < other.words.size) other.words[i].toLong() and MASK32 else 0L
            val diff = a - b - borrow
            out[i] = diff.toInt()
            borrow = if (diff < 0) 1L else 0L
        }
        return fromTrimmed(out)
    }

    operator fun compareTo(other: BigUint): Int {
        if (words.size != other.words.size) return words.size.compareTo(other.words.size)
        for (i in words.lastIndex downTo 0) {
            val a = words[i].toLong() and MASK32
            val b = other.words[i].toLong() and MASK32
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    operator fun div(divisor: BigUint): BigUint {
        val diffBits = bitLength() - divisor.bitLength()
        if (diffBits < 0) return ZERO
        var remainder = this
        val qWords = IntArray((diffBits ushr 5) + 1)
        for (shift in diffBits downTo 0) {
            val shifted = divisor.shiftLeft(shift)
            if (remainder >= shifted) {
                remainder -= shifted
                qWords[shift ushr 5] = qWords[shift ushr 5] or (1 shl (shift and 31))
            }
        }
        return fromTrimmed(qWords)
    }

    private fun multiplySmall(factor: Long): BigUint {
        if (words.isEmpty()) return ZERO
        val out = IntArray(words.size + 1)
        var carry = 0L
        for (i in words.indices) {
            val prod = (words[i].toLong() and MASK32) * factor + carry
            out[i] = prod.toInt()
            carry = prod ushr 32
        }
        out[words.size] = carry.toInt()
        return fromTrimmed(out)
    }

    companion object {
        private const val MASK32 = 0xFFFF_FFFFL
        private val ZERO = BigUint(IntArray(0))

        fun one(): BigUint = BigUint(intArrayOf(1))

        fun pow10(exp: Int): BigUint {
            var acc = one()
            var remaining = exp
            while (remaining >= 9) {
                acc = acc.multiplySmall(1_000_000_000L)
                remaining -= 9
            }
            var tail = 1L
            repeat(remaining) { tail *= 10L }
            return if (tail == 1L) acc else acc.multiplySmall(tail)
        }

        private fun fromTrimmed(raw: IntArray): BigUint {
            var size = raw.size
            while (size > 0 && raw[size - 1] == 0) size--
            return if (size == raw.size) BigUint(raw) else BigUint(raw.copyOf(size))
        }
    }
}
