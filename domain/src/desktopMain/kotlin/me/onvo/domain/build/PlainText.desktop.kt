package me.onvo.domain.build

import java.text.Normalizer

internal actual fun plainText(text: String): String = Normalizer
    .normalize(text, Normalizer.Form.NFKD)
    .lowercase()
    .filterNot { it == ARABIC_STRETCH || Character.getType(it) == Character.NON_SPACING_MARK.toInt() || Character.getType(it) == Character.ENCLOSING_MARK.toInt() }
    .trim()

private const val ARABIC_STRETCH = '\u0640'
