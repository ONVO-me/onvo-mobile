package me.onvo.ui.feature.auth

import me.onvo.presentation.feature.auth.AuthToastMessage
import me.onvo.ui.common.trNow

/**
 * Resolves an [AuthToastMessage] to its localized string using design-system's `trNow`.
 */
internal fun AuthToastMessage.resolve(): String = when (this) {
    is AuthToastMessage.Key -> {
        val pairs = args.entries.map { (k, v) -> k to (v as Any?) }.toTypedArray()
        trNow(key, *pairs)
    }
    is AuthToastMessage.OAuthOnly -> {
        val list =
            if (providers.isEmpty()) {
                trNow("auth.login.socialSignInFallback")
            } else {
                providers.joinToString(" / ") { provider ->
                    provider.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                    }
                }
            }
        val key = if (hasEmail) "auth.login.errorOauth" else "auth.login.errorOauthNoEmail"
        trNow(key, "providers" to list)
    }
    is AuthToastMessage.Raw -> text
}
