package me.onvo.play.json

/** The bytes this text takes as UTF-8. A lone surrogate counts as the replacement character. */
fun String.utf8Count(): Int {
    var count = 0
    var index = 0
    while (index < length) {
        val char = this[index]
        when {
            char.code < 0x80 -> count += 1
            char.code < 0x800 -> count += 2
            char.isHighSurrogate() && index + 1 < length && this[index + 1].isLowSurrogate() -> {
                count += 4
                index += 1
            }
            else -> count += 3
        }
        index += 1
    }
    return count
}

/** Whether a surrogate stands here without its partner, which UTF-8 cannot carry. */
internal fun CharSequence.isLoneSurrogate(index: Int): Boolean {
    val char = this[index]
    if (!char.isSurrogate()) return false
    return if (char.isHighSurrogate()) {
        index + 1 >= length || !this[index + 1].isLowSurrogate()
    } else {
        index == 0 || !this[index - 1].isHighSurrogate()
    }
}
