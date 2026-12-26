package me.onvo.core.text

import platform.Foundation.NSCharacterSet
import platform.Foundation.NSString
import platform.Foundation.precomposedStringWithCanonicalMapping

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun String.composed(): String = (this as NSString).precomposedStringWithCanonicalMapping

actual fun categoryOf(codePoint: Int): CharCategory {
    if (codePoint in 0..0xFFFF) {
        return codePoint.toChar().category
    }
    val cp = codePoint.toUInt()
    return when {
        NSCharacterSet.nonBaseCharacterSet.longCharacterIsMember(cp) -> CharCategory.NON_SPACING_MARK
        NSCharacterSet.letterCharacterSet.longCharacterIsMember(cp) -> CharCategory.OTHER_LETTER
        NSCharacterSet.decimalDigitCharacterSet.longCharacterIsMember(cp) -> CharCategory.DECIMAL_DIGIT_NUMBER
        NSCharacterSet.whitespaceAndNewlineCharacterSet.longCharacterIsMember(cp) -> CharCategory.SPACE_SEPARATOR
        NSCharacterSet.punctuationCharacterSet.longCharacterIsMember(cp) -> CharCategory.OTHER_PUNCTUATION
        NSCharacterSet.symbolCharacterSet.longCharacterIsMember(cp) -> CharCategory.OTHER_SYMBOL
        else -> CharCategory.OTHER_SYMBOL
    }
}
