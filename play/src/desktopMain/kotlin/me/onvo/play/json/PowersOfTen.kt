package me.onvo.play.json

import java.math.BigInteger

internal actual fun powersOfTen(
    lowest: Int,
    highest: Int,
): LongArray {
    val halves = LongArray(2 * (highest - lowest + 1))
    val one = BigInteger.ONE
    for (power in lowest..highest) {
        val whole = BigInteger.TEN.pow(if (power < 0) -power else power)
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
