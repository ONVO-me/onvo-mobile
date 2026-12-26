package me.onvo.core.format

/** The writing direction of what people write. An Arabic post in an English app still starts on the right. */
object TextDirection {
    /** True when the first letter belongs to a right-to-left script. Digits, signs and emoji do not decide. */
    fun isRtl(text: String): Boolean = ofFirstLetter(text) ?: false

    /** Null when there is no letter at all, so the direction of the app fits best. */
    fun ofFirstLetter(text: String): Boolean? {
        for (char in text) {
            when (char.code) {
                in 0x0590..0x08FF, in 0xFB1D..0xFDFF, in 0xFE70..0xFEFC -> if (char.isLetter()) return true
                else -> if (char.isLetter()) return false
            }
        }
        return null
    }
}
