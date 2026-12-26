package me.onvo.domain.people

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")

internal actual fun stripAccents(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(MARKS, "")
