package me.onvo.domain.build

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCompatibilityMapping

@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun plainText(text: String): String = (text as NSString)
    .decomposedStringWithCompatibilityMapping
    .lowercase()
    .filterNot {
        it == ARABIC_STRETCH ||
            it.category == CharCategory.NON_SPACING_MARK ||
            it.category == CharCategory.ENCLOSING_MARK
    }.trim()

private const val ARABIC_STRETCH = '\u0640'
