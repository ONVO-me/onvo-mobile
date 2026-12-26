package me.onvo.domain.people

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCompatibilityMapping

@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun stripAccents(text: String): String = (text as NSString)
    .decomposedStringWithCompatibilityMapping
    .filterNot { it.category == CharCategory.NON_SPACING_MARK }
