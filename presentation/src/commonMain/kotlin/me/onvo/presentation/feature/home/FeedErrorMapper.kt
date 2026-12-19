package me.onvo.presentation.feature.home

import me.onvo.core.error.AppError
import me.onvo.core.ui.UiText

/**
 * Maps an [AppError] to a localized [UiText] suitable for feed error states and toast messages.
 * Preserves server-supplied messages when available instead of dropping them (iOS bug #22).
 */
internal fun AppError.toFeedUiText(): UiText = when (this) {
    is AppError.Network.ClientError -> body?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { UiText.DynamicString(it) }
        ?: UiText.Resource("toast.networkError")
    is AppError.Network.Conflict -> message?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { UiText.DynamicString(it) }
        ?: UiText.Resource("toast.networkError")
    is AppError.Network.NoConnection,
    is AppError.Network.Timeout,
    is AppError.Network.ServerError,
    is AppError.Network.Serialization,
    is AppError.Network.RateLimited,
    is AppError.Network.RegionBlocked,
    is AppError.Network.Unknown,
    -> UiText.Resource("toast.networkError")
    else -> UiText.Resource("toast.networkError")
}
