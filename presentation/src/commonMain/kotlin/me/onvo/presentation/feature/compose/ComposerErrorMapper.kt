package me.onvo.presentation.feature.compose

import me.onvo.core.error.AppError
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.PostContent

internal fun AppError.toComposerUiText(): UiText = when (this) {
    is AppError.Network.ClientError -> {
        val message = body?.trim().orEmpty()
        if (message.isNotEmpty()) UiText.DynamicString(message) else UiText.Resource("toast.networkError")
    }
    is AppError.Network.Conflict -> {
        val msg = message?.trim().orEmpty()
        if (msg.isNotEmpty()) UiText.DynamicString(msg) else UiText.Resource("toast.networkError")
    }
    else -> UiText.Resource("toast.networkError")
}

/** Extracts the user-authored body text from any [PostContent] variant. */
fun PostContent.bodyText(): String = when (this) {
    is PostContent.Text -> text
    is PostContent.Media -> text.orEmpty()
    is PostContent.Music -> text.orEmpty()
    is PostContent.Drawing -> text.orEmpty()
    is PostContent.Code -> text.orEmpty()
    is PostContent.Repost -> text.orEmpty()
    is PostContent.Movie -> text.orEmpty()
}
