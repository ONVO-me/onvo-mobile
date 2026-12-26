package me.onvo.play.json

import kotlin.math.abs

/** Numbers as JavaScript reads and writes them. */
internal object JSONNumber {
    /**
     * Appends what `JSON.stringify` writes: the shortest digits that read back as the same
     * number, `0` for negative zero and `null` for anything that is not finite.
     */
    fun append(
        value: Double,
        output: StringBuilder,
    ) {
        if (!value.isFinite()) {
            output.append("null")
            return
        }
        val size = abs(value)
        if (size < 1e15 && size == size.toLong().toDouble()) {
            output.append(value.toLong())
            return
        }
        if (value < 0) output.append('-')
        val shortest = ShortestDecimal.of(size)
        val digits = shortest.digits.toString()
        val count = digits.length
        // The number is 0.digits * 10^point.
        val point = count + shortest.exponent
        // The layout rules of Number::toString in ECMA-262.
        when {
            point in count..21 -> {
                output.append(digits)
                repeat(point - count) { output.append('0') }
            }
            point in 1..21 -> output.append(digits, 0, point).append('.').append(digits, point, count)
            point in -5..0 -> {
                output.append("0.")
                repeat(-point) { output.append('0') }
                output.append(digits)
            }
            else -> {
                output.append(digits[0])
                if (count > 1) output.append('.').append(digits, 1, count)
                val exponent = point - 1
                output.append(if (exponent < 0) "e-" else "e+").append(abs(exponent))
            }
        }
    }

    /** The value of text that already follows the JSON number grammar. */
    fun parse(
        text: String,
        start: Int,
        end: Int,
    ): Double {
        // Up to 15 digits and a small power of ten are exact in one division.
        val isNegative = text[start] == '-'
        var mantissa = 0L
        var digits = 0
        var fraction = 0
        var isAfterPoint = false
        for (index in (if (isNegative) start + 1 else start) until end) {
            val char = text[index]
            if (char == '.') {
                isAfterPoint = true
            } else if (char in '0'..'9' && digits < 15) {
                mantissa = mantissa * 10 + (char - '0')
                digits += 1
                if (isAfterPoint) fraction += 1
            } else {
                return text.substring(start, end).toDouble()
            }
        }
        val value = if (fraction == 0) mantissa.toDouble() else mantissa.toDouble() / powersOfTen[fraction]
        return if (isNegative) -value else value
    }

    private val powersOfTen =
        doubleArrayOf(1.0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15)
}
