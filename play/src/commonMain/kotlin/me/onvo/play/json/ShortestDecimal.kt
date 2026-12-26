package me.onvo.play.json

/** `digits * 10^exponent`, without zeros at the end. */
internal class ShortestDecimal private constructor(
    val digits: Long,
    val exponent: Int,
) {
    /**
     * Finds the shortest decimal that reads back as the same number, and of these the closest.
     * This is the Schubfach algorithm of Raffaello Giulietti. `Double.toString` is no help: on
     * Android it sometimes writes more digits than needed.
     */
    companion object {
        private const val HIDDEN_BIT = 1L shl 52
        private const val LOWEST_POWER = -292
        private const val HIGHEST_POWER = 324

        /** The upper 128 bits of the powers of ten, rounded up, as pairs of high and low halves. */
        private val powers: LongArray by lazy { powersOfTen(LOWEST_POWER, HIGHEST_POWER) }

        /** @param value finite and above zero. */
        fun of(value: Double): ShortestDecimal {
            val bits = value.toRawBits()
            val fraction = bits and (HIDDEN_BIT - 1)
            val biased = (bits ushr 52).toInt() and 0x7FF
            val c = if (biased == 0) fraction else fraction or HIDDEN_BIT
            val q = maxOf(biased, 1) - 1075
            // The gap below a power of two is half as wide as the one above it.
            val isLowerCloser = fraction == 0L && biased > 1

            val k = (q * 1_262_611 - (if (isLowerCloser) 524_031 else 0)) shr 22
            val h = q + (-k * 1_741_647 shr 19) + 1
            val high = powers[2 * (-k - LOWEST_POWER)]
            val low = powers[2 * (-k - LOWEST_POWER) + 1]
            val middle = 4 * c
            val lower = scaled(high, low, (middle - (if (isLowerCloser) 1 else 2)) shl h)
            val exact = scaled(high, low, middle shl h)
            val upper = scaled(high, low, (middle + 2) shl h)
            // Halfway cases read back as the even neighbour.
            val open = c and 1
            val from = lower + open
            val to = upper - open

            val s = exact / 4
            if (s >= 10) {
                val short = s / 10
                val isBelowInside = from <= 40 * short
                val isAboveInside = 40 * short + 40 <= to
                if (isBelowInside != isAboveInside) return trimmed(if (isAboveInside) short + 1 else short, k + 1)
            }
            val isBelowInside = from <= 4 * s
            val isAboveInside = 4 * s + 4 <= to
            if (isBelowInside != isAboveInside) return trimmed(if (isAboveInside) s + 1 else s, k)
            val half = 4 * s + 2
            val roundsUp = exact > half || (exact == half && s and 1 != 0L)
            return trimmed(if (roundsUp) s + 1 else s, k)
        }

        private fun trimmed(
            digits: Long,
            exponent: Int,
        ): ShortestDecimal {
            var short = digits
            var power = exponent
            while (short % 10 == 0L) {
                short /= 10
                power += 1
            }
            return ShortestDecimal(short, power)
        }

        /** The upper 64 bits of `power * value`. The last bit also tells whether anything was cut off. */
        private fun scaled(
            high: Long,
            low: Long,
            value: Long,
        ): Long {
            val rest = high * value
            val sum = rest + upperHalf(low, value)
            val carry = if (sum.toULong() < rest.toULong()) 1 else 0
            val isCut = if (sum.toULong() > 1uL) 1L else 0L
            return (upperHalf(high, value) + carry) or isCut
        }

        /** The upper 64 bits of an unsigned product. */
        private fun upperHalf(
            a: Long,
            b: Long,
        ): Long {
            val aLow = a and 0xFFFF_FFFFL
            val aHigh = a ushr 32
            val bLow = b and 0xFFFF_FFFFL
            val bHigh = b ushr 32
            val low = aLow * bLow
            val first = aHigh * bLow + (low ushr 32)
            val second = aLow * bHigh + (first and 0xFFFF_FFFFL)
            return aHigh * bHigh + (first ushr 32) + (second ushr 32)
        }
    }
}

/**
 * For every power in the range, `10^power` scaled by a power of two to exactly 128 bits and
 * rounded up. High half first.
 */
internal expect fun powersOfTen(
    lowest: Int,
    highest: Int,
): LongArray
