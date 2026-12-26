package me.onvo.feature.games.state

import me.onvo.core.error.AppError
import me.onvo.core.text.Strings

/** Why a bookmark was taken back, in one line. */
fun saveFailure(error: AppError): String = Strings.text(
    when (error) {
        is AppError.Network.NoConnection -> "games.offline.action"
        is AppError.Network.RateLimited -> "toast.rateLimited"
        else -> "games.save.failed"
    },
)
