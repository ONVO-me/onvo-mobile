package me.onvo.feature.settings.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.text.Strings
import me.onvo.design.theme.LocalLanguage

/** A text that a view model chose. It is put into words where it is shown, in the language of that moment. */
@Immutable
data class Words(
    val key: String,
    /** Texts, numbers, or other [Words] for the places in the text. */
    val values: Map<String, Any?> = emptyMap(),
    val count: Int? = null,
) {
    constructor(key: String, vararg values: Pair<String, Any?>) : this(key, values.toMap())

    fun text(language: String): String {
        val filled = values.mapValues { (_, value) -> if (value is Words) value.text(language) else value }
        return if (count == null) Strings.text(key, language, filled) else Strings.plural(key, count, language, filled)
    }
}

@Composable
fun Words.text(): String = text(LocalLanguage.current)

/**
 * Why a change was not saved, in our own words. The server's are in English and meant for
 * developers. Null when the app says it elsewhere, as it does when the login has ended.
 */
fun AppError.words(otherwise: String): Words? {
    val wait = (this as? AppError.Network.RateLimited)?.retryAfterSeconds
    return when {
        this is AppError.Auth.SessionExpired -> null
        isOffline -> Words("settings.save.offline")
        // The server knows how long it takes. Otherwise it is a matter of seconds.
        wait != null && wait > 20 -> Words("auth.error.wait", count = ceil(wait / 60.0).toInt().coerceAtLeast(1))
        status == 429 -> Words("settings.save.limited")
        else -> Words(otherwise)
    }
}
