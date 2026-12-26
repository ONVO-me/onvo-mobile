package me.onvo.core.text

import java.text.Normalizer

actual fun String.composed(): String = Normalizer.normalize(this, Normalizer.Form.NFC)

actual fun categoryOf(codePoint: Int): CharCategory = CharCategory.valueOf(Character.getType(codePoint))
